#!/usr/bin/env python3
"""Release notes and commit-subject checks, built from the commit messages.

Two commands, standard library only:

    python3 scripts/release_notes.py notes [--from REF] [--to REF] [--version V] [--repo OWNER/REPO] [--all]
    python3 scripts/release_notes.py check [--base REF] [--to REF]

`notes` writes Markdown to standard output for the commits in `FROM..TO`. `FROM` defaults
to the version tag before `TO` (none: the whole history). `check` fails when a commit
in `BASE..TO` does not follow the convention in `docs/workflow.md`.

The convention is Conventional Commits with sentence-case subjects::

    type(scope)!: Imperative sentence without a final period

    Body: why, and what else changed.

    Release-Note: One sentence for the people who use the app, in German.

Types: feat, fix, perf, refactor, docs, test, build, ci, chore, revert. `!` or a
`BREAKING CHANGE:` line in the body marks a change that needs a word before updating.
`Release-Note:` replaces the subject in the notes (any number of lines), and
`Release-Note: skip` keeps a commit out of them.
"""

from __future__ import annotations

import argparse
import re
import subprocess
import sys
from dataclasses import dataclass, field
from datetime import date

#: type -> (heading, shown in the notes by default), in the order the notes list them.
TYPES: dict[str, tuple[str, bool]] = {
    "feat": ("Neu", True),
    "fix": ("Behoben", True),
    "perf": ("Schneller", True),
    "revert": ("Zurückgenommen", True),
    "refactor": ("Unter der Haube", False),
    "build": ("Build", False),
    "ci": ("CI", False),
    "test": ("Tests", False),
    "docs": ("Dokumentation", False),
    "chore": ("Wartung", False),
}

BREAKING_HEADING = "Vor dem Update"
LEGACY_HEADING = "Weitere Änderungen"

MAX_SUBJECT_LENGTH = 72

SUBJECT = re.compile(
    r"^(?P<type>[a-z]+)(?:\((?P<scope>[^()\s][^()]*)\))?(?P<bang>!)?: (?P<description>\S.*)$"
)
TRAILER = re.compile(r"^(?P<key>[A-Za-z][A-Za-z-]*|BREAKING CHANGE): ?(?P<value>.*)$")

#: Subjects that are bookkeeping, never a change of their own.
IGNORED_SUBJECT = re.compile(r"^(Release v\d|fixup! |squash! |amend! |Merge )")


@dataclass
class Commit:
    sha: str
    subject: str
    body: str = ""
    type: str | None = None
    scope: str | None = None
    description: str = ""
    breaking: bool = False
    notes: list[str] = field(default_factory=list)
    skipped: bool = False

    @property
    def conventional(self) -> bool:
        return self.type is not None


def parse_commit(sha: str, subject: str, body: str = "") -> Commit:
    """Reads the subject and the trailers of one commit message."""
    commit = Commit(sha=sha, subject=subject.strip(), body=body)
    match = SUBJECT.match(commit.subject)
    if match and match["type"] in TYPES:
        commit.type = match["type"]
        commit.scope = match["scope"]
        commit.breaking = bool(match["bang"])
        commit.description = match["description"].strip()
    else:
        commit.description = commit.subject

    # Trailers are read from the last paragraph of the body only, so a sentence of
    # prose that happens to start with "Release-Note:" is not mistaken for one.
    paragraphs = [p for p in re.split(r"\n\s*\n", body.strip()) if p.strip()]
    lines = paragraphs[-1].splitlines() if paragraphs else []
    breaking_lines = [line for line in body.splitlines() if line.startswith("BREAKING CHANGE:")]
    if breaking_lines:
        commit.breaking = True
    for line in lines:
        trailer = TRAILER.match(line.strip())
        if not trailer or trailer["key"] != "Release-Note":
            continue
        value = trailer["value"].strip()
        if value.lower() == "skip":
            commit.skipped = True
        elif value:
            commit.notes.append(value)
    return commit


def breaking_text(commit: Commit) -> str:
    """What to tell the reader about a breaking change: its own sentence, else the subject."""
    for line in commit.body.splitlines():
        if line.startswith("BREAKING CHANGE:"):
            text = line.split(":", 1)[1].strip()
            if text:
                return text
    return commit.notes[0] if commit.notes else commit.description


def entry_lines(commit: Commit) -> list[str]:
    """The bullets one commit contributes to its section."""
    if commit.notes:
        return [f"- {note}" for note in commit.notes]
    prefix = f"**{commit.scope}:** " if commit.scope else ""
    return [f"- {prefix}{commit.description}"]


def render(
    commits: list[Commit],
    *,
    version: str | None = None,
    compare_url: str | None = None,
    include_internal: bool = False,
    today: date | None = None,
) -> str:
    """The notes for [commits], newest first, as Markdown."""
    kept = [c for c in commits if not c.skipped and not IGNORED_SUBJECT.match(c.subject)]

    sections: list[tuple[str, list[str]]] = []

    breaking = [c for c in kept if c.breaking]
    if breaking:
        sections.append((BREAKING_HEADING, [f"- {breaking_text(c)}" for c in breaking]))

    for type_, (heading, shown) in TYPES.items():
        if not (shown or include_internal):
            continue
        lines = [line for c in kept if c.type == type_ for line in entry_lines(c)]
        if lines:
            sections.append((heading, lines))

    legacy = [line for c in kept if not c.conventional for line in entry_lines(c)]
    if legacy:
        sections.append((LEGACY_HEADING, legacy))

    out: list[str] = []
    if version:
        out.append(f"## {version} – {(today or date.today()).isoformat()}")
        out.append("")
    if not sections:
        out.append("Keine Änderungen, die Nutzerinnen und Nutzer bemerken.")
    for heading, lines in sections:
        out.append(f"### {heading}")
        out.append("")
        out.extend(lines)
        out.append("")
    if compare_url:
        out.append(f"Alle Änderungen: {compare_url}")
        out.append("")
    return "\n".join(out).rstrip("\n") + "\n"


def problems(commit: Commit) -> list[str]:
    """Why [commit]'s subject breaks the convention; empty when it does not."""
    subject = commit.subject
    if IGNORED_SUBJECT.match(subject):
        return []
    found: list[str] = []
    if not commit.conventional:
        found.append(
            "needs a type prefix: " + ", ".join(TYPES) + " — e.g. 'fix(planner): Keep the pulled card under the finger'"
        )
        return found
    first = commit.description[0]
    if first.isalpha() and not first.isupper():
        found.append("the description starts in sentence case ('Add …', not 'add …')")
    if commit.description.endswith("."):
        found.append("no full stop at the end of the subject")
    if len(subject) > MAX_SUBJECT_LENGTH:
        found.append(f"subject is {len(subject)} characters, the limit is {MAX_SUBJECT_LENGTH}")
    return found


def git(*args: str) -> str:
    result = subprocess.run(["git", *args], capture_output=True, text=True, check=False)
    if result.returncode != 0:
        raise SystemExit(f"git {' '.join(args)} failed: {result.stderr.strip()}")
    return result.stdout


def log(revision_range: str) -> list[Commit]:
    """The non-merge commits of [revision_range], newest first."""
    raw = git("log", "--no-merges", "--format=%H%x1f%s%x1f%b%x1e", revision_range)
    commits = []
    for record in raw.split("\x1e"):
        if not record.strip():
            continue
        sha, subject, body = record.strip("\n").split("\x1f", 2)
        commits.append(parse_commit(sha.strip(), subject, body))
    return commits


def previous_tag(to: str) -> str | None:
    """The newest version tag strictly before [to], or None for the first release."""
    result = subprocess.run(
        ["git", "describe", "--tags", "--abbrev=0", "--match", "v[0-9]*", f"{to}^"],
        capture_output=True,
        text=True,
        check=False,
    )
    return result.stdout.strip() or None if result.returncode == 0 else None


def command_notes(args: argparse.Namespace) -> int:
    start = args.from_ref or previous_tag(args.to)
    commits = log(f"{start}..{args.to}" if start else args.to)
    compare = None
    if args.repo and start and args.version:
        compare = f"https://github.com/{args.repo}/compare/{start}...{args.version}"
    sys.stdout.write(
        render(commits, version=args.version, compare_url=compare, include_internal=args.all)
    )
    return 0


def command_check(args: argparse.Namespace) -> int:
    base = args.base or git("merge-base", "origin/main", args.to).strip()
    failed = 0
    for commit in log(f"{base}..{args.to}"):
        for message in problems(commit):
            failed += 1
            print(f"{commit.sha[:10]}  {commit.subject}\n    {message}")
    if failed:
        print(f"\n{failed} problem(s). See docs/workflow.md, section 'Commit-Nachrichten und Release Notes'.")
        return 1
    print("Commit subjects follow the convention.")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)

    notes = sub.add_parser("notes", help="write release notes for FROM..TO to standard output")
    notes.add_argument("--from", dest="from_ref", help="first excluded revision (default: previous version tag)")
    notes.add_argument("--to", default="HEAD", help="last included revision (default: HEAD)")
    notes.add_argument("--version", help="heading, e.g. v1.2.3; also names the compare link")
    notes.add_argument("--repo", help="OWNER/REPO, for the compare link")
    notes.add_argument("--all", action="store_true", help="include refactor, docs, test, build, ci and chore")
    notes.set_defaults(run=command_notes)

    check = sub.add_parser("check", help="fail when a commit subject breaks the convention")
    check.add_argument("--base", help="first excluded revision (default: merge base with origin/main)")
    check.add_argument("--to", default="HEAD")
    check.set_defaults(run=command_check)

    args = parser.parse_args(argv)
    return args.run(args)


if __name__ == "__main__":
    sys.exit(main())
