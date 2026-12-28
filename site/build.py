#!/usr/bin/env python3
"""
Builds the Zenith website (copied from Aquilo's site builder) into _site/.

    pip install markdown
    python site/build.py            # writes _site/
    python -m http.server -d _site  # preview at http://localhost:8000

Pages:
  index.html        landing page (site/pages/index.html)
  download.html     latest release + every release, from the GitHub API
  changelog.html    CHANGELOG.md
  privacy.html      site/pages/privacy.md
  wiki/*.html       every file in docs/ (Home.md becomes wiki/index.html), in the order of site/wiki.py

Release data comes from the GitHub API at build time. Set GITHUB_TOKEN to avoid the
anonymous rate limit (the workflow does this). If the API can't be reached, the pages still
build and just link to the GitHub releases page.
"""
import html
import json
import os
import re
import shutil
import sys
import urllib.request
from datetime import datetime
from pathlib import Path

import markdown

from wiki import PAGES, WIKI  # the pages, in site/wiki.py

ROOT = Path(__file__).resolve().parent.parent
SITE = ROOT / "site"
OUT = ROOT / "_site"
REPO = os.environ.get("GITHUB_REPOSITORY", "lionblaze55/zenith")
REPO_URL = f"https://github.com/{REPO}"


# ---------------------------------------------------------------------------------------------
# Releases

def fetch_releases():
    req = urllib.request.Request(f"https://api.github.com/repos/{REPO}/releases?per_page=50",
                                 headers={"Accept": "application/vnd.github+json", "User-Agent": "zenith-site"})
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        req.add_header("Authorization", f"Bearer {token}")
    try:
        with urllib.request.urlopen(req, timeout=20) as r:
            data = json.load(r)
    except Exception as e:  # offline, rate limited, no releases yet
        print(f"note: couldn't load releases ({e}); building without them", file=sys.stderr)
        return []
    out = []
    for rel in data:
        if rel.get("draft"):
            continue
        apk = next((a for a in rel.get("assets", []) if a["name"].endswith(".apk")), None)
        out.append({
            "tag": rel["tag_name"],
            "version": rel["tag_name"].lstrip("v"),
            "name": rel.get("name") or rel["tag_name"],
            "date": datetime.strptime(rel["published_at"], "%Y-%m-%dT%H:%M:%SZ"),
            "body": rel.get("body") or "",
            "url": rel["html_url"],
            "prerelease": rel.get("prerelease", False),
            "apk": apk["browser_download_url"] if apk else None,
            "apk_name": apk["name"] if apk else None,
            "size": apk["size"] if apk else 0,
        })
    return out


def mb(n):
    return f"{n / 1_048_576:.1f} MB"


def nice_date(d):
    return f"{d:%B} {d.day}, {d.year}"


# ---------------------------------------------------------------------------------------------
# Markdown

MD_EXT = ["tables", "fenced_code", "toc", "sane_lists", "attr_list"]


def md(text):
    page_html = markdown.markdown(text, extensions=MD_EXT, extension_configs={"toc": {"permalink": "#"}})
    return re.sub(r'<pre><code class="language-diff">(.*?)</code></pre>', color_diff, page_html, flags=re.S)


def color_diff(m):
    """Colours the added and removed lines of an example, and puts each file's name in a bar above its lines."""
    out = []
    for line in m.group(1).rstrip("\n").split("\n"):
        file = re.fullmatch(r"@@ (.+) @@", line)
        kind = "file" if file else {"+": "add", "-": "del"}.get(line[:1], "")
        out.append(f'<span class="{kind}">{file.group(1) if file else line or " "}</span>')
    return f'<pre class="diff"><code>{"".join(out)}</code></pre>'


def contents(page_html):
    """An "On this page" list for a long page, from its headings. Empty for a short one."""
    headings = re.findall(r'<h([23]) id="([^"]+)">(.*?)<a class="headerlink"', page_html, re.S)
    if len(headings) < 8:
        return ""
    links = "".join(f'<a class="h{level}" href="#{anchor}">{text}</a>' for level, anchor, text in headings)
    return f'<nav class="on-page" aria-label="On this page"><p class="eyebrow">On this page</p>{links}</nav>'


def fix_links(page_html, in_wiki):
    """Points .md links at the generated pages, and source paths at the GitHub repo."""
    names = {name for name, _ in PAGES}

    def repl(m):
        href = m.group(1)
        if re.match(r"^[a-z]+:|^#", href):
            return m.group(0)
        path, _, anchor = href.partition("#")
        anchor = f"#{anchor}" if anchor else ""
        stem = Path(path).stem
        if path.endswith(".md") and stem in names:
            target = ("" if in_wiki else "wiki/") + ("index" if stem == "Home" else stem) + ".html"
            return f'href="{target}{anchor}"'
        if path.endswith("CHANGELOG.md"):
            return f'href="{"../" if in_wiki else ""}changelog.html{anchor}"'
        # Anything else is a file in the repo. Wiki links are relative to docs/.
        import posixpath
        clean = posixpath.normpath(posixpath.join("docs", path)) if in_wiki else posixpath.normpath(path)
        kind = "tree" if clean.endswith("/") or "." not in posixpath.basename(clean) else "blob"
        return f'href="{REPO_URL}/{kind}/main/{clean}{anchor}"'

    page_html = re.sub(r'href="([^"]+)"', repl, page_html)
    # Images in docs/ point at ../site/assets/ (so they show on GitHub too); on the site that's assets/.
    return page_html.replace('src="../site/assets/', f'src="{"../" if in_wiki else ""}assets/')


def first_heading(text, fallback):
    m = re.search(r"^#\s+(.+)$", text, re.M)
    return m.group(1).strip() if m else fallback


def strip_first_heading(text):
    return re.sub(r"^#\s+.+\n", "", text, count=1)


# ---------------------------------------------------------------------------------------------
# Template

TEMPLATE = (SITE / "template.html").read_text()


def page(out_rel, title, body, active="", description="", extra_head=""):
    depth = out_rel.count("/")
    base = "../" * depth
    doc = (TEMPLATE
           .replace("{{body}}", body)
           .replace("{{title}}", html.escape(title))
           .replace("{{description}}", html.escape(description or "A free, open-source night sky app for Android: point your phone at the sky to see the stars, planets, Moon and constellations."))
           .replace("{{base}}", base)
           .replace("{{repo}}", REPO_URL)
           .replace("{{extra_head}}", extra_head)
           .replace("{{year}}", str(datetime.now().year)))
    for key in ["home", "wiki", "download", "changelog"]:
        doc = doc.replace("{{active_" + key + "}}", ' aria-current="page"' if key == active else "")
    target = OUT / out_rel
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(doc)


# ---------------------------------------------------------------------------------------------
# Pages

def build_index(releases):
    latest = next((r for r in releases if not r["prerelease"]), None)
    body = (SITE / "pages" / "index.html").read_text()
    if latest and latest["apk"]:
        button = (f'<a class="btn primary" href="{latest["apk"]}" data-latest-apk>'
                  f'Download <span data-latest-version>{latest["version"]}</span></a>')
        meta = (f'<span data-latest-meta>APK · {mb(latest["size"])} · {nice_date(latest["date"])}</span>')
    else:
        button = f'<a class="btn primary" href="{REPO_URL}/releases/latest" data-latest-apk>Download</a>'
        meta = '<span data-latest-meta>APK from GitHub releases</span>'
    body = body.replace("{{download_button}}", button).replace("{{download_meta}}", meta)
    page("index.html", "Zenith · night sky app for Android", body, "home")


def build_download(releases):
    latest = next((r for r in releases if not r["prerelease"]), None)
    parts = ['<section class="wrap narrow prose-page">', "<h1>Download</h1>"]
    if latest:
        parts.append(f'''
<div class="release-card latest">
  <div class="release-head">
    <div>
      <p class="eyebrow">Latest version</p>
      <h2>Zenith {html.escape(latest["version"])}</h2>
      <p class="muted">{nice_date(latest["date"])}{" · " + mb(latest["size"]) if latest["apk"] else ""}</p>
    </div>
    {f'<a class="btn primary" href="{latest["apk"]}">Download APK</a>' if latest["apk"] else ""}
  </div>
  <div class="prose">{md(latest["body"])}</div>
</div>''')
    else:
        parts.append(f'<p>Releases are published on <a href="{REPO_URL}/releases">GitHub</a>.</p>')

    parts.append('''
<h2>Installing</h2>
<ol>
  <li>Download the APK on your phone.</li>
  <li>Open it. Android asks once if your browser may install apps. Allow it.</li>
  <li>Updates install over the top and keep your settings. Zenith can also update itself from inside the app.</li>
</ol>
<p class="muted">Needs Android 8.0 or newer and OpenGL ES 3.0. No Google Play Services required.</p>''')

    older = [r for r in releases if r is not latest]
    if older:
        parts.append("<h2>Earlier versions</h2>")
        for r in older:
            parts.append(f'''
<details class="release-card">
  <summary><span><strong>{html.escape(r["version"])}</strong>{" · pre-release" if r["prerelease"] else ""}</span>
    <span class="muted">{nice_date(r["date"])}</span></summary>
  <div class="prose">{md(r["body"])}</div>
  {f'<p><a href="{r["apk"]}">{html.escape(r["apk_name"])}</a> · {mb(r["size"])}</p>' if r["apk"] else ""}
</details>''')
    parts.append(f'<p class="muted small">Every release and its checksum is on <a href="{REPO_URL}/releases">GitHub</a>.</p>')
    parts.append("</section>")
    page("download.html", "Download · Zenith", "\n".join(parts), "download")


def build_changelog():
    text = (ROOT / "CHANGELOG.md").read_text()
    body = f'<section class="wrap narrow prose-page"><div class="prose">{fix_links(md(text), False)}</div></section>'
    page("changelog.html", "Changelog · Zenith", body, "changelog")


def build_privacy():
    text = (SITE / "pages" / "privacy.md").read_text()
    body = f'<section class="wrap narrow prose-page"><div class="prose">{md(text)}</div></section>'
    page("privacy.html", "Privacy · Zenith", body)


def wiki_nav(current):
    """The sidebar: a heading and links for each part of the wiki."""
    out = []
    for heading, pages in WIKI:
        out.append(f'<p class="eyebrow">{html.escape(heading)}</p>')
        for name, label in pages:
            href = "index.html" if name == "Home" else f"{name}.html"
            here = ' aria-current="page"' if name == current else ""
            out.append(f'<a href="{href}"{here}>{html.escape(label)}</a>')
    return "\n    ".join(out)


def build_wiki():
    for name, label in PAGES:
        text = (ROOT / "docs" / f"{name}.md").read_text()
        title = first_heading(text, label)
        content = fix_links(md(text), True)
        content = content.replace("</h1>", "</h1>" + contents(content), 1)
        edit = f'{REPO_URL}/edit/main/docs/{name}.md'
        body = f'''
<div class="wrap wiki">
  <details class="wiki-menu"><summary>Wiki pages</summary><nav class="wiki-nav" aria-label="Wiki pages">
    {wiki_nav(name)}
  </nav></details>
  <nav class="wiki-nav wide" aria-label="Wiki pages">
    {wiki_nav(name)}
  </nav>
  <article class="prose">
    {content}
    <p class="edit"><a href="{edit}">Edit this page on GitHub</a></p>
  </article>
</div>'''
        out = "wiki/index.html" if name == "Home" else f"wiki/{name}.html"
        page(out, f"{title} · Zenith wiki", body, "wiki")


def main():
    if OUT.exists():
        shutil.rmtree(OUT)
    OUT.mkdir()
    shutil.copytree(SITE / "assets", OUT / "assets")
    (OUT / ".nojekyll").write_text("")
    releases = fetch_releases()
    build_index(releases)
    build_download(releases)
    build_changelog()
    build_privacy()
    build_wiki()
    print(f"built {sum(1 for _ in OUT.rglob('*.html'))} pages into {OUT}")


if __name__ == "__main__":
    main()
