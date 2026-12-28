#!/usr/bin/env python3
"""
Keeps the wiki (docs/) honest, and applies its recipes. Needs nothing but Python 3.

    python tools/docs.py                         check every page
    python tools/docs.py apply "Desert ground"   make the changes under that heading in your copy
    python tools/docs.py list                    the recipes there are

The check fails if:
  - a page is missing from the sidebar (site/wiki.py), or the sidebar names one that isn't there;
  - a link to another page, a heading, a picture or a file in the project goes nowhere;
  - a page mentions a file, class or function that isn't in the code any more;
  - a recipe no longer fits the code.

So when you rename or remove something, run it: it lists what to change in the docs. The Build
workflow runs it too.

A recipe is a code block marked "diff" that starts by naming a file:

    ```diff
    @@ GroundPass.kt @@
     a line that's there already, to find the place
    -a line to take out
    +a line to put in
    ```

or a whole new file, marked "kotlin", whose first line is "// New file: path/from/the/project".
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "site"))
from wiki import PAGES  # noqa: E402  (site/wiki.py)

FENCE = re.compile(r"^```(\S*)[^\n]*\n(.*?)^```$", re.M | re.S)


def project_files():
    """Every file git knows about, and new ones it would add, as paths from the project's root."""
    out = subprocess.run(["git", "ls-files", "-co", "--exclude-standard"], cwd=ROOT, capture_output=True, text=True, check=True)
    return [Path(p) for p in out.stdout.splitlines() if (ROOT / p).exists()]


def find(files, name):
    """The project files a name like "GroundPass.kt" or "app/build.gradle.kts" can mean."""
    parts = Path(name).parts
    return [f for f in files if f.parts[-len(parts):] == parts]


# ---- Recipes ----

class Change:
    """One change to one file. [before] is None for a new file."""

    def __init__(self, file, before, after):
        self.file, self.before, self.after = file, before, after


def recipes(text):
    """The changes in a page: a list of (heading, [Change]), in order."""
    out = []
    position = 0
    heading = ""
    for m in FENCE.finditer(text):
        for h in re.finditer(r"^#+ (.+)$", FENCE.sub("", text[position:m.start()]), re.M):
            heading = h.group(1).strip()
        position = m.end()
        language, code = m.groups()
        changes = []
        if language == "diff":
            for file, body in re.findall(r"^@@ (.+?) @@\n(.*?)(?=^@@ |\Z)", code, re.M | re.S):
                lines = body.splitlines()
                before = "\n".join(l[1:] for l in lines if not l.startswith("+"))
                after = "\n".join(l[1:] for l in lines if not l.startswith("-"))
                changes.append(Change(file, before, after))
        elif language == "kotlin" and code.startswith("// New file: "):
            first, _, rest = code.partition("\n")
            changes.append(Change(first.removeprefix("// New file: ").strip(), None, rest))
        if changes:
            if not out or out[-1][0] != heading:
                out.append((heading, []))
            out[-1][1].extend(changes)
    return out


def place(files, change):
    """Where a change goes: (path, text with the change made), or an explanation of why it doesn't fit."""
    if change.before is None:
        path = ROOT / change.file
        return (path, change.after) if not path.exists() else f"{change.file} is there already"
    found = find(files, change.file)
    if len(found) != 1:
        return f"{len(found)} files are called {change.file}"
    path = ROOT / found[0]
    text = path.read_text()
    # Whole lines only.
    count = f"\n{text}\n".count(f"\n{change.before}\n")
    if count != 1:
        return f"these lines are in {change.file} {count} times, not once:\n" + re.sub("^", "      ", change.before, flags=re.M)
    return path, f"\n{text}\n".replace(f"\n{change.before}\n", f"\n{change.after}\n")[1:-1]


def apply(wanted):
    matches = [(page, changes) for page, _ in PAGES for heading, changes in recipes((ROOT / "docs" / f"{page}.md").read_text())
               if heading.lower() == wanted.lower()]
    if len(matches) != 1:
        sys.exit(f"No recipe called \"{wanted}\". Try: python tools/docs.py list")
    for change in matches[0][1]:
        result = place(project_files(), change)
        if isinstance(result, str):
            sys.exit(f"This change doesn't fit your copy: {result}")
        path, text = result
        path.write_text(text)
        print(f"changed {path.relative_to(ROOT)}" if change.before is not None else f"made    {path.relative_to(ROOT)}")


# ---- Checks ----

def slug(heading):
    """The anchor the website and GitHub give a heading."""
    plain = re.sub(r"[`*]|\]\([^)]*\)|\[", "", heading).strip().lower()
    return re.sub(r"[\s]+", "-", re.sub(r"[^\w\s-]", "", plain))


def check():
    files = project_files()
    kotlin = "\n".join((ROOT / f).read_text() for f in files if f.suffix in {".kt", ".kts", ".toml", ".py", ".yml", ".xml", ".sh"})
    words = set(re.findall(r"\w+", kotlin))
    names = {name for name, _ in PAGES}
    pages = {p.stem: p.read_text() for p in sorted((ROOT / "docs").glob("*.md"))}
    problems = []

    for name in sorted(names - pages.keys()):
        problems.append(f"site/wiki.py lists {name}, but there's no docs/{name}.md")
    for name in sorted(pages.keys() - names):
        problems.append(f"docs/{name}.md isn't in site/wiki.py, so it's not in the sidebar")

    anchors = {name: {slug(h) for h in re.findall(r"^#+ (.+)$", FENCE.sub("", text), re.M)} for name, text in pages.items()}
    readme = {"README.md": (ROOT / "README.md").read_text()}
    for page, text in [(f"docs/{n}.md", t) for n, t in pages.items()] + list(readme.items()):
        def problem(what):
            problems.append(f"{page}: {what}")

        prose = FENCE.sub("", text)
        own = Path(page).stem
        for link in re.findall(r"\]\(([^)\s]+)\)", prose):
            if re.match(r"[a-z]+:", link):
                continue
            target, _, anchor = link.partition("#")
            path = (ROOT / page).parent / target if target else ROOT / page
            if not path.exists():
                problem(f"the link to {link} goes nowhere")
            elif anchor and path.suffix == ".md" and anchor not in anchors.get(path.stem, set()):
                problem(f"there's no heading #{anchor} in {path.stem}")

        # Names the page itself introduces, in its examples of new code.
        added = {w for _, changes in recipes(text) for c in changes for w in re.findall(r"\w+", c.after)}
        made = {Path(c.file).name for _, changes in recipes(text) for c in changes if c.before is None}
        for code in re.findall(r"`([^`\n]+)`", prose):
            for file in re.findall(r"[\w./-]+\.(?:kts?|py|yml|toml|xml|sh|json|bin|tsv|webp|png|jpg|css|ttf)\b", code):
                generated = file.startswith(("app/build/", "sky/build/", "sky-", "scene-")) or "*" in code or "<" in code
                if not generated and not find(files, file.lstrip("./")) and Path(file).name not in made:
                    problem(f"`{file}` isn't in the project")
            # Names like SkyCamera, flyTo, Frame.closeUp or NAME_FIXES.
            if re.fullmatch(r"[A-Za-z_][\w.]*(\(\))?", code) and re.search(r"[a-z][A-Z]|_[A-Z]", code) and "/" not in code:
                for word in re.findall(r"\w+", code):
                    if word not in words and word not in added:
                        problem(f"`{code}`: there's no {word} in the code")

        for heading, changes in recipes(text):
            for change in changes:
                result = place(files, change)
                if isinstance(result, str):
                    problem(f"the recipe \"{heading}\" doesn't fit any more: {result}")

    for p in problems:
        print(p)
    if problems:
        sys.exit(f"\n{len(problems)} thing(s) to fix")
    print(f"{len(pages)} pages, {sum(len(recipes(t)) for t in pages.values())} recipes: all fine")


def main():
    parser = argparse.ArgumentParser(description="Checks the wiki against the code, or applies one of its recipes.")
    parser.add_argument("what", nargs="?", default="check", choices=["check", "apply", "list"])
    parser.add_argument("recipe", nargs="?", help="the recipe's heading")
    args = parser.parse_args()
    if args.what == "check":
        check()
    elif args.what == "list":
        for page, _ in PAGES:
            for heading, changes in recipes((ROOT / "docs" / f"{page}.md").read_text()):
                print(f"{heading}  ({page}, {len(changes)} change{'s' if len(changes) != 1 else ''})")
    else:
        apply(args.recipe or "")


if __name__ == "__main__":
    main()
