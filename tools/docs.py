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

A recipe is all the changes under one heading. A change is a code block marked "diff" that starts by
naming a file:

    ```diff
    @@ GroundPass.kt @@
     a line that's there already, to find the place
    -a line to take out
    +a line to put in
    ```

or a whole new file, marked "kotlin", whose first line is "// New file: path/from/the/project".
Android Studio adds imports by itself, so the pages leave them out. For "apply", name them in a
comment after the block, which readers don't see:

    <!-- imports GroundPass.kt: some.package.Name another.package.Name -->

Headings with a number, like "2. The questions", are steps of the recipe named by the heading above
them.
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "site"))
from wiki import PAGES  # noqa: E402  (site/wiki.py)

# Names and files the pages mention that aren't meant to be in the project.
ELSEWHERE = {"ANDROID_HOME", "remapCoordinateSystem", "stringResource", "mars.jpg", "in.png", "out.webp", "File.kt"}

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

BLOCK = re.compile(FENCE.pattern + r"|^<!-- imports (?P<file>\S+): (?P<names>[^\n]+?) -->$|^#+ (?P<heading>[^\n]+)$", re.M | re.S)


def recipes(text):
    """
    The recipes in a page: a list of (heading, changes). A change is (file, before, after): the lines
    to find and what to put there. [before] is None for a new file, and [after] is a list of names for
    imports.
    """
    out = []
    heading = ""
    for m in BLOCK.finditer(text):
        changes = []
        if m["heading"]:
            if not re.match(r"\d+\. ", m["heading"]):
                heading = m["heading"].strip()
        elif m["file"]:
            changes.append((m["file"], "", m["names"].split()))
        elif m[1] == "diff":
            for file, body in re.findall(r"^@@ (.+?) @@\n(.*?)(?=^@@ |\Z)", m[2], re.M | re.S):
                lines = body.splitlines()
                before = "\n".join(line[1:] for line in lines if not line.startswith("+"))
                after = "\n".join(line[1:] for line in lines if not line.startswith("-"))
                changes.append((file, before, after))
        elif m[1] == "kotlin" and m[2].startswith("// New file: "):
            first, _, rest = m[2].partition("\n")
            changes.append((first.removeprefix("// New file: ").strip(), None, rest))
        if changes:
            if not out or out[-1][0] != heading:
                out.append((heading, []))
            out[-1][1].extend(changes)
    return out


def carry_out(changes, files):
    """
    Makes a recipe's changes without saving them. Returns {path: new text}. Raises ValueError if one
    doesn't fit.
    """
    texts = {}
    for file, before, after in changes:
        if before is None:
            if (ROOT / file).exists():
                raise ValueError(f"{file} is there already")
            texts[Path(file)] = after
            continue
        found = [p for p in find(files, file)] or [p for p in texts if p.name == file]
        if len(found) != 1:
            raise ValueError(f"{len(found)} files are called {file}")
        path = found[0]
        text = texts.get(path) or (ROOT / path).read_text()
        if isinstance(after, list):
            wanted = {f"import {name}" for name in after}
            present = re.findall(r"^import .+$", text, re.M)
            start = text.index(present[0])
            end = text.index(present[-1], start) + len(present[-1])
            texts[path] = text[:start] + "\n".join(sorted(wanted | set(present))) + text[end:]
            continue
        # Whole lines only.
        count = f"\n{text}".count(f"\n{before}\n")
        if count != 1:
            raise ValueError(f"these lines are in {file} {count} times, not once:\n" + re.sub("^", "      ", before, flags=re.M))
        texts[path] = f"\n{text}".replace(f"\n{before}\n", f"\n{after}\n")[1:]
    return texts


def all_recipes():
    """(page, heading, changes) for every recipe in the wiki."""
    for page, _ in PAGES:
        for heading, changes in recipes((ROOT / "docs" / f"{page}.md").read_text()):
            yield page, heading, changes


def apply(wanted):
    matches = [changes for _, heading, changes in all_recipes() if heading.lower() == wanted.lower()]
    if len(matches) != 1:
        sys.exit(f"No recipe called \"{wanted}\". Try: python tools/docs.py list")
    try:
        texts = carry_out(matches[0], project_files())
    except ValueError as problem:
        sys.exit(f"It doesn't fit your copy: {problem}")
    for path, text in texts.items():
        print(("changed " if (ROOT / path).exists() else "made    ") + str(path))
        (ROOT / path).write_text(text)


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
        changes = [change for _, all_changes in recipes(text) for change in all_changes]
        added = {word for _, _, after in changes if isinstance(after, str) for word in re.findall(r"\w+", after)}
        made = {Path(file).name for file, before, _ in changes if before is None}
        for code in re.findall(r"`([^`\n]+)`", prose):
            mentioned = re.findall(r"[\w./-]+\.(?:kts?|py|yml|toml|xml|sh|json|bin|tsv|webp|png|jpg|css|ttf|md|html)\b", code)
            for file in mentioned:
                generated = "/build/" in file or file.startswith("_site/") or "*" in code or "<" in code
                known = find(files, file.split(".../")[-1].removeprefix("./")) or Path(file).name in made | ELSEWHERE
                if not generated and not known:
                    problem(f"`{file}` isn't in the project")
            # Names like SkyCamera, flyTo, Frame.closeUp or NAME_FIXES.
            if not mentioned and re.fullmatch(r"[A-Za-z_][\w.]*(\(\))?", code) and re.search(r"[a-z][A-Z]|_[A-Z]", code):
                for word in re.findall(r"\w+", code):
                    if word not in words | added | ELSEWHERE:
                        problem(f"`{code}`: there's no {word} in the code")

        for heading, changes in recipes(text):
            try:
                carry_out(changes, files)
            except ValueError as why:
                problem(f"the recipe \"{heading}\" doesn't fit the code: {why}")

    count = len(list(all_recipes()))
    if count == 0:
        problems.append("no recipes found at all, so this script must be broken")

    for p in problems:
        print(p)
    if problems:
        sys.exit(f"\n{len(problems)} thing(s) to fix")
    print(f"{len(pages)} pages, {count} recipes: all fine")


def main():
    parser = argparse.ArgumentParser(description="Checks the wiki against the code, or applies one of its recipes.")
    parser.add_argument("what", nargs="?", default="check", choices=["check", "apply", "list"])
    parser.add_argument("recipe", nargs="?", help="the recipe's heading")
    args = parser.parse_args()
    if args.what == "check":
        check()
    elif args.what == "list":
        for page, heading, _ in all_recipes():
            print(f"{heading}  (docs/{page}.md)")
    else:
        apply(args.recipe or "")


if __name__ == "__main__":
    main()
