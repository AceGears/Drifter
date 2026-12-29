#!/usr/bin/env python3
"""Static sanity checks for the parts of the project that cannot be compiled offline.

It is not a compiler. It catches the mistakes that are cheap to find without one:
  1. XML files that are not well formed.
  2. `libs.*` references in build files with no entry in the version catalog.
  3. Modules in settings.gradle.kts without a build file (and the reverse).
  4. Imports of project symbols that do not exist.
  5. Names used in a file that are imported elsewhere in the project but not in that file
     (a likely missing import), and capitalised names that are not known at all.
Exit status is non-zero if checks 1-4 fail. Check 5 prints candidates for a human to read.
"""
import re
import sys
import xml.etree.ElementTree as ET
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SKIP = {"build", ".gradle", ".git", "tools", ".superpowers"}
errors = []
notes = []


def files(pattern):
    for path in ROOT.rglob(pattern):
        if not SKIP.intersection(path.relative_to(ROOT).parts):
            yield path


# 1. XML
xml_count = 0
for path in files("*.xml"):
    xml_count += 1
    try:
        ET.parse(path)
    except ET.ParseError as error:
        errors.append(f"XML {path.relative_to(ROOT)}: {error}")

# 2. Version catalog
catalog = (ROOT / "gradle/libs.versions.toml").read_text()
section = None
aliases = {"libraries": set(), "plugins": set(), "versions": set()}
for line in catalog.splitlines():
    header = re.match(r"\[(\w+)\]", line)
    if header:
        section = header.group(1)
        continue
    entry = re.match(r"([A-Za-z0-9_-]+)\s*=", line)
    if entry and section in aliases:
        aliases[section].add(entry.group(1).replace("-", ".").replace("_", "."))
for name in re.findall(r'version\.ref\s*=\s*"([^"]+)"', catalog):
    if name.replace("-", ".") not in aliases["versions"]:
        errors.append(f"catalog: version.ref '{name}' is not defined")
gradle_files = list(files("*.gradle.kts"))
for path in gradle_files:
    text = path.read_text()
    for ref in re.findall(r"libs\.plugins\.([A-Za-z0-9_.]+)", text):
        if ref not in aliases["plugins"]:
            errors.append(f"{path.relative_to(ROOT)}: unknown plugin alias libs.plugins.{ref}")
    for ref in re.findall(r"libs\.(?!plugins\.|versions\.)([A-Za-z0-9_.]+)", text):
        if ref not in aliases["libraries"]:
            errors.append(f"{path.relative_to(ROOT)}: unknown library alias libs.{ref}")

# 3. Modules
settings = (ROOT / "settings.gradle.kts").read_text()
included = set(re.findall(r'include\("(:[^"]+)"\)', settings))
for module in included:
    if not (ROOT / module.strip(":").replace(":", "/") / "build.gradle.kts").exists():
        errors.append(f"settings: {module} has no build.gradle.kts")
for path in gradle_files:
    if path.parent != ROOT:
        module = ":" + str(path.parent.relative_to(ROOT)).replace("/", ":")
        if module not in included:
            errors.append(f"{module} has a build file but is not included in settings")
    for dep in re.findall(r'project\("(:[^"]+)"\)', path.read_text()):
        if dep not in included:
            errors.append(f"{path.relative_to(ROOT)}: depends on unknown module {dep}")

# Module dependency closure, to check that a file only imports from modules it can see.
module_of = {}
deps = defaultdict(set)
api_deps = defaultdict(set)
for path in gradle_files:
    if path.parent == ROOT:
        continue
    module = ":" + str(path.parent.relative_to(ROOT)).replace("/", ":")
    text = path.read_text()
    deps[module] = set(re.findall(r'(?:implementation|api|androidTestImplementation|testImplementation)\(project\("(:[^"]+)"\)\)', text))
    api_deps[module] = set(re.findall(r'api\(project\("(:[^"]+)"\)\)', text))


def visible(module):
    seen = set(deps[module])
    frontier = list(seen)
    while frontier:
        for transitive in api_deps[frontier.pop()]:
            if transitive not in seen:
                seen.add(transitive)
                frontier.append(transitive)
    return seen | {module}


# 4 and 5. Kotlin
kotlin = [p for p in files("*.kt")]
declared = defaultdict(set)      # package -> top-level names
package_module = defaultdict(set)
sources = {}
decl_re = re.compile(r"^(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:public|internal|private|protected|abstract|open|sealed|data|enum|annotation|inline|const|suspend|lateinit|override|fun|value)\s+)*(?:class|interface|object|typealias|fun|val|var)\s+(?:<[^>]+>\s+)?(?:[\w.<>?, ]+\.)?(\w+)", re.M)


def strip_xml_comments(text):
    return re.sub(r"<!--.*?-->", "", text, flags=re.S)


def strip(text):
    text = re.sub(r"/\*.*?\*/", " ", text, flags=re.S)
    text = re.sub(r"//[^\n]*", " ", text)
    text = re.sub(r'"""(?:.|\n)*?"""', '""', text)
    text = re.sub(r'"(?:\\.|[^"\\\n])*"', '""', text)
    text = re.sub(r"'(?:\\.|[^'\\])+'", "' '", text)
    return text


for path in kotlin:
    raw = path.read_text()
    text = strip(raw)
    package = re.search(r"^package\s+([\w.]+)", text, re.M).group(1)
    rel = path.relative_to(ROOT).parts
    module = ":" + ":".join(rel[: rel.index("src")])
    sources[path] = (package, module, text)
    package_module[package].add(module)
    for match in decl_re.finditer(text):
        declared[package].add(match.group(1))
    for match in re.finditer(r"^\s*(?:@\w+(?:\([^)]*\))?\s*)*(?:(?:internal|private|public)\s+)?(?:val|fun)\s+(?:<[^>]+>\s+)?[\w.<>?, ]+\.(\w+)", text, re.M):
        declared[package].add(match.group(1))

imported_anywhere = set()
for path, (package, module, text) in sources.items():
    for target, alias in re.findall(r"^import\s+([\w.]+)(?:\s+as\s+(\w+))?", text, re.M):
        imported_anywhere.add(alias or target.rsplit(".", 1)[1])
        if target.startswith("com.acegears.drifter."):
            target_package, name = target.rsplit(".", 1)
            if target_package in declared:
                if name not in declared[target_package] and name != "R":
                    errors.append(f"{path.relative_to(ROOT)}: import {target} — no such declaration")
                elif "/src/test/" not in str(path) and not (package_module[target_package] & visible(module)):
                    errors.append(f"{path.relative_to(ROOT)}: imports {target} but {module} does not depend on its module")
            else:
                # e.g. an import of a nested name: package part is really Class
                outer_package, outer = target_package.rsplit(".", 1)
                if outer not in declared.get(outer_package, set()):
                    errors.append(f"{path.relative_to(ROOT)}: import {target} — unknown package or class")

BUILTIN = set("""String Int Long Float Double Boolean Unit Any Nothing Char Byte Short Number Array List Set Map
MutableList MutableSet MutableMap Collection Pair Triple Comparator Regex Exception RuntimeException
IllegalArgumentException IllegalStateException UnsupportedOperationException SecurityException Throws Suppress
ArrayList HashMap HashSet LinkedHashMap Enum Charsets Math System ByteArray IntArray LongArray FloatArray
Sequence Iterable Comparable Lazy Result Throwable Error StringBuilder Thread Integer Override Deprecated
JvmStatic JvmField JvmName JvmOverloads Volatile Synchronized Stable Long_ T R V K E S Any_ Runnable Class
OptIn""".split())

for path, (package, module, text) in sorted(sources.items()):
    if "/src/test/" in str(path):
        continue
    imports = {alias or target.rsplit(".", 1)[1] for target, alias in re.findall(r"^import\s+([\w.]+)(?:\s+as\s+(\w+))?", text, re.M)}
    body = re.sub(r"^(?:package|import)\s+[^\n]+", "", text, flags=re.M)
    local = set(re.findall(r"(?:class|interface|object|typealias|fun|val|var)\s+(?:<[^>]+>\s+)?(?:[\w.<>?, ]+\.)?(\w+)", body))
    local |= set(re.findall(r"^\s+([A-Z][A-Z0-9_]*)(?:\(|,|\s*$|;)", body, re.M))            # enum entries
    local |= set(re.findall(r"<(?:reified\s+)?([A-Z]\w*)(?:\s*:|>|,)", body))                 # type parameters
    params = set(re.findall(r"[(,]\s*(?:val\s+|var\s+|vararg\s+)?(\w+)\s*:", body)) | set(re.findall(r"[{,]\s*(\w+)\s*(?:->|,)", body))
    known = imports | local | declared[package] | BUILTIN
    missing = set()
    for match in re.finditer(r"(?<![\w.@])([A-Za-z_]\w*)", body):
        name = match.group(1)
        if name in known or name in params:
            continue
        before = body[max(0, match.start() - 1):match.start()]
        if name[0].isupper():
            if name not in missing:
                missing.add(name)
                why = "imported elsewhere, not here" if name in imported_anywhere else "not known anywhere"
                notes.append(f"{path.relative_to(ROOT)}: {name} ({why})")
    # extension functions and top-level functions that some other file needed an import for
    for match in re.finditer(r"(\.?)\b([a-z]\w*)\s*(?:\(|\{|<)", body):
        name = match.group(2)
        if name in imported_anywhere and name not in imports and name not in local and name not in declared[package] and name not in params:
            if name not in missing:
                missing.add(name)
                notes.append(f"{path.relative_to(ROOT)}: {name}() is imported in other files but not in this one")
    for match in re.finditer(r"\.\b(dp|sp)\b", body):
        if match.group(1) not in imports and match.group(1) not in missing:
            missing.add(match.group(1))
            notes.append(f"{path.relative_to(ROOT)}: .{match.group(1)} used without import")

# Privacy guards. Drifter writes no logs: a log line is how a file path, lyrics, subtitle text
# or text typed for speech would leave the app. It also opens no network connections.
FORBIDDEN_CALLS = [
    (r"\bandroid\.util\.Log\b|\bLog\.(?:v|d|i|w|e|wtf)\(", "writes to the system log"),
    (r"\bprintln\(|\.printStackTrace\(", "prints to the system log"),
    (r"\bjava\.net\.(?:URL|HttpURLConnection|Socket)\b|\bHttpURLConnection\b|\bokhttp3\.", "opens a network connection"),
    (r"\bandroid\.webkit\.", "uses a web view"),
]
for path in kotlin:
    relative = str(path.relative_to(ROOT))
    if "/src/test/" in relative:
        continue
    text = strip(path.read_text(encoding="utf-8"))
    for pattern, what in FORBIDDEN_CALLS:
        if re.search(pattern, text):
            errors.append(f"{relative}: {what}")
for path in files("**/AndroidManifest.xml"):
    if "android.permission.INTERNET" in strip_xml_comments(path.read_text(encoding="utf-8")):
        errors.append(f"{path.relative_to(ROOT)}: asks for the INTERNET permission")

print(f"{xml_count} XML files, {len(gradle_files)} Gradle files, {len(kotlin)} Kotlin files, {len(included)} modules")
for line in errors:
    print("ERROR", line)
for line in notes:
    print("check", line)
print(f"{len(errors)} errors, {len(notes)} names to check by eye")
sys.exit(1 if errors else 0)
