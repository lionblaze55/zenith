"""
The wiki's pages, in the order the sidebar shows them: heading, then (file name in docs/, title).

Add a page here when you add a file to docs/. tools/docs.py complains if the two don't match.
"""

WIKI = [
    ("Wiki", [
        ("Home", "Overview"),
    ]),
    ("Using Zenith", [
        ("Getting-started", "Getting started"),
        ("Learning-the-sky", "Learning the sky"),
        ("Exploring-the-sky", "Exploring the sky"),
        ("Time-travel", "Time travel"),
        ("Tonight", "Tonight"),
        ("Layers-and-settings", "Layers and settings"),
        ("Troubleshooting", "Troubleshooting"),
        ("Accuracy", "Accuracy"),
        ("Credits", "Credits"),
    ]),
    ("Developer guide", [
        ("Setting-up", "Setting up"),
        ("Architecture", "How the code is laid out"),
        ("How-to-change-things", "How to change things"),
        ("Adding-an-object", "Adding a kind of object"),
        ("App-guide", "The app"),
        ("Graphics-guide", "Graphics"),
        ("Astronomy-guide", "Astronomy"),
        ("Sky-data", "Sky data"),
        ("Building-and-testing", "Building and testing"),
        ("Fixing-problems", "Fixing problems"),
        ("Releasing", "Releasing"),
        ("Keeping-up-to-date", "Keeping up to date"),
        ("Making-your-own-version", "Making your own version"),
        ("Glossary", "Glossary"),
    ]),
]

# Just the pages.
PAGES = [page for _, pages in WIKI for page in pages]
