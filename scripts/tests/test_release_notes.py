"""What a reader of the release notes and a contributor writing a commit see."""

import importlib.util
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from datetime import date

SCRIPT = Path(__file__).resolve().parents[1] / "release_notes.py"
SPEC = importlib.util.spec_from_file_location("eta_release_notes", SCRIPT)
release_notes = importlib.util.module_from_spec(SPEC)
sys.modules[SPEC.name] = release_notes
SPEC.loader.exec_module(release_notes)


def commit(subject: str, body: str = "", sha: str = "abc1234") -> "release_notes.Commit":
    return release_notes.parse_commit(sha, subject, body)


class ParseCommitTest(unittest.TestCase):
    def test_type_scope_and_description_are_read_from_the_subject(self):
        parsed = commit("fix(planner): Keep the pulled card under the finger")

        self.assertEqual("fix", parsed.type)
        self.assertEqual("planner", parsed.scope)
        self.assertEqual("Keep the pulled card under the finger", parsed.description)
        self.assertFalse(parsed.breaking)

    def test_an_exclamation_mark_marks_a_breaking_change(self):
        self.assertTrue(commit("feat!: Move the backup to the cloud").breaking)

    def test_a_breaking_change_line_in_the_body_marks_it_too(self):
        parsed = commit("feat: Add schema 39", "BREAKING CHANGE: Back up before updating.")

        self.assertTrue(parsed.breaking)
        self.assertEqual("Back up before updating.", release_notes.breaking_text(parsed))

    def test_an_unknown_type_is_not_a_convention_subject(self):
        self.assertFalse(commit("wip: Try something").conventional)

    def test_a_subject_without_a_prefix_is_kept_whole(self):
        parsed = commit("Swipe right to delete, return or cancel rows (#61)")

        self.assertFalse(parsed.conventional)
        self.assertEqual("Swipe right to delete, return or cancel rows (#61)", parsed.description)

    def test_release_note_trailers_are_read_from_the_last_paragraph_only(self):
        body = (
            "Release-Note: not a trailer, it is prose in the first paragraph\n\n"
            "- bullet\n\n"
            "Release-Note: Der Revolver ist jetzt eine einzelne Karte.\n"
            "Release-Note: Er braucht weniger Platz."
        )

        self.assertEqual(
            ["Der Revolver ist jetzt eine einzelne Karte.", "Er braucht weniger Platz."],
            commit("feat: Make the revolver one card", body).notes,
        )

    def test_release_note_skip_keeps_a_commit_out(self):
        self.assertTrue(commit("fix: Typo", "Release-Note: skip").skipped)


class RenderTest(unittest.TestCase):
    TODAY = date(2026, 12, 1)

    def render(self, commits, **kwargs):
        return release_notes.render(commits, today=self.TODAY, **kwargs)

    def test_user_visible_types_are_grouped_and_internal_ones_left_out(self):
        notes = self.render(
            [
                commit("feat(planner): Show a now-line"),
                commit("fix: Keep the day open"),
                commit("perf: Draw the week once"),
                commit("docs: Describe the lanes"),
                commit("test: Pin the lanes"),
                commit("refactor: Split the screen"),
                commit("chore: Bump Gradle"),
            ]
        )

        self.assertEqual(
            "### Neu\n\n- **planner:** Show a now-line\n\n"
            "### Behoben\n\n- Keep the day open\n\n"
            "### Schneller\n\n- Draw the week once\n",
            notes,
        )

    def test_all_adds_the_internal_sections(self):
        notes = self.render([commit("docs: Describe the lanes")], include_internal=True)

        self.assertIn("### Dokumentation\n\n- Describe the lanes", notes)

    def test_a_release_note_replaces_the_subject(self):
        notes = self.render(
            [commit("feat: Make the revolver one card", "Release-Note: Der Revolver braucht weniger Platz.")]
        )

        self.assertIn("- Der Revolver braucht weniger Platz.", notes)
        self.assertNotIn("Make the revolver", notes)

    def test_skipped_commits_and_release_bookkeeping_do_not_appear(self):
        notes = self.render(
            [
                commit("fix: Typo", "Release-Note: skip"),
                commit("Release v1.2.3"),
                commit("fixup! feat: Show a now-line"),
                commit("feat: Show a now-line"),
            ]
        )

        self.assertEqual("### Neu\n\n- Show a now-line\n", notes)

    def test_breaking_changes_come_first_under_their_own_heading(self):
        notes = self.render(
            [
                commit("feat: Add schema 39", "BREAKING CHANGE: Back up before updating."),
                commit("fix: Keep the day open"),
            ]
        )

        self.assertTrue(notes.startswith("### Vor dem Update\n\n- Back up before updating."))
        self.assertLess(notes.index("Vor dem Update"), notes.index("Neu"))

    def test_commits_from_before_the_convention_are_listed_rather_than_lost(self):
        notes = self.render([commit("Swipe right to delete rows (#61)")])

        self.assertEqual("### Weitere Änderungen\n\n- Swipe right to delete rows (#61)\n", notes)

    def test_version_and_compare_link_are_written_when_given(self):
        notes = self.render(
            [commit("fix: Keep the day open")],
            version="v1.2.3",
            compare_url="https://github.com/o/r/compare/v1.2.2...v1.2.3",
        )

        self.assertTrue(notes.startswith("## v1.2.3 – 2026-12-01\n"))
        self.assertTrue(notes.endswith("Alle Änderungen: https://github.com/o/r/compare/v1.2.2...v1.2.3\n"))

    def test_a_release_with_nothing_to_say_says_so(self):
        self.assertIn("Keine Änderungen", self.render([commit("docs: Describe the lanes")]))


class ProblemsTest(unittest.TestCase):
    def test_a_conforming_subject_has_no_problems(self):
        self.assertEqual([], release_notes.problems(commit("feat(ui): Show a now-line")))

    def test_a_missing_prefix_is_named(self):
        self.assertTrue(any("type prefix" in p for p in release_notes.problems(commit("Show a now-line"))))

    def test_lower_case_and_a_final_full_stop_are_named(self):
        found = release_notes.problems(commit("fix: keep the day open."))

        self.assertEqual(2, len(found))

    def test_a_subject_over_the_limit_is_named(self):
        long = "fix: " + "Keep " * 20

        self.assertTrue(any("characters" in p for p in release_notes.problems(commit(long.strip()))))

    def test_merges_and_release_bookkeeping_are_not_checked(self):
        self.assertEqual([], release_notes.problems(commit("Merge branch 'dev/x'")))
        self.assertEqual([], release_notes.problems(commit("Release v1.2.3")))


class GitHistoryTest(unittest.TestCase):
    """Against a real repository: the range, the previous tag, merges."""

    def run_git(self, cwd, *args):
        env = {
            **os.environ,
            "GIT_AUTHOR_NAME": "t", "GIT_AUTHOR_EMAIL": "t@example.com",
            "GIT_COMMITTER_NAME": "t", "GIT_COMMITTER_EMAIL": "t@example.com",
        }
        # A contributor's own signing and hook settings must not decide whether this test runs.
        isolated = ["-c", "commit.gpgsign=false", "-c", "tag.gpgsign=false", "-c", "core.hooksPath=/dev/null"]
        return subprocess.run(
            ["git", *isolated, *args], cwd=cwd, env=env, capture_output=True, text=True, check=True
        ).stdout

    def test_notes_cover_the_commits_since_the_previous_version_tag(self):
        with tempfile.TemporaryDirectory() as directory:
            self.run_git(directory, "init", "-q", "-b", "main")
            for subject in ("feat: Old feature", "fix: Old fix"):
                self.run_git(directory, "commit", "-q", "--allow-empty", "-m", subject)
            self.run_git(directory, "tag", "v1.0.0")
            self.run_git(directory, "commit", "-q", "--allow-empty", "-m", "feat: New feature", "-m", "Release-Note: Neu und besser.")
            self.run_git(directory, "commit", "-q", "--allow-empty", "-m", "fix: New fix")
            self.run_git(directory, "tag", "v1.1.0")

            previous = os.getcwd()
            os.chdir(directory)
            try:
                self.assertEqual("v1.0.0", release_notes.previous_tag("v1.1.0"))
                commits = release_notes.log("v1.0.0..v1.1.0")
            finally:
                os.chdir(previous)

        self.assertEqual(["New fix", "New feature"], [c.description for c in commits])
        self.assertEqual(["Neu und besser."], commits[1].notes)

    def test_the_first_release_has_no_previous_tag(self):
        with tempfile.TemporaryDirectory() as directory:
            self.run_git(directory, "init", "-q", "-b", "main")
            self.run_git(directory, "commit", "-q", "--allow-empty", "-m", "feat: First")
            self.run_git(directory, "tag", "v1.0.0")

            previous = os.getcwd()
            os.chdir(directory)
            try:
                self.assertIsNone(release_notes.previous_tag("v1.0.0"))
            finally:
                os.chdir(previous)


if __name__ == "__main__":
    unittest.main()
