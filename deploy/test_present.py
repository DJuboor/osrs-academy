"""deploy/present.py: what ships says what is true now."""
from pathlib import Path

from present import check


def write(root: Path, name: str, text: str) -> str:
    (root / name).parent.mkdir(parents=True, exist_ok=True)
    (root / name).write_text(text)
    return name


def test_a_dated_or_planned_comment_is_refused_and_a_cited_one_kept(tmp_path):
    # Given comments that date a change, name a plan item or an issue, and ones that cite a source or are code
    f = write(tmp_path, "A.kt", "\n".join([
        "val a = 1 // the rule since 2026-12-09",
        "// the arms (PLAN R40)",
        "// fixed for players (#188)",
        "// the wiki's page, read 2026-12-02",
        "// as upstream #2793 has it",
        "const val PLAN = 3",
        'val s = "2026-12-09"',
    ]))
    # When the check reads it
    bad = check([f], tmp_path)
    # Then the three are refused and the rest kept
    assert [b.split(":")[1] for b in bad] == ["1", "2", "3"]


def test_names_come_from_the_private_list_only(tmp_path):
    # Given a doc naming a person, and the private list
    f = write(tmp_path, "README.md", "Decided by bramble.\n")
    # When there is no list, Then nothing is refused; with one naming them, the line is
    assert check([f], tmp_path) == []
    write(tmp_path, ".present-names", "# names\n\\bbramble\\b\n")
    assert len(check([f], tmp_path)) == 1
