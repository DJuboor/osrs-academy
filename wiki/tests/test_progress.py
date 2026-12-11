"""The content progress board renders from wiki/progress.jsonl and refuses a broken line."""

from pathlib import Path

import pytest


import progress  # noqa: E402

BOARD = Path(__file__).resolve().parents[2] / "wiki/progress.jsonl"


def test_the_real_board_loads_and_every_item_is_on_the_page():
    # Given the board as committed, When it renders, Then each item is a row, the counts add up and upstream refs link
    items = progress.load(BOARD)
    page = progress.page(items)
    assert len(items) > 100 and all(f'id="{it["id"]}"' in page for it in items)
    assert sum(progress.api(items)["counts"].values()) == len(items)
    assert 'href="https://gitlab.com/2009scape/2009scape/-/merge_requests/2556"' in page  # Shilo Village's open MR
    assert 'href="https://gitlab.com/2009scape/2009scape/-/issues/1373"' in page  # Underground Pass's transcript


def test_a_broken_line_is_named(tmp_path):
    # Given a board with two sessions' edits colliding, When it loads, Then the error names the line and the problem
    f = tmp_path / "progress.jsonl"
    f.write_text('{"id": "q-a", "title": "A", "kind": "quest", "status": "proposed"}\n'
                 '{"id": "q-a", "title": "A again", "kind": "quest", "status": "proposed"}\n')
    with pytest.raises(ValueError, match="progress.jsonl:2: id 'q-a' is already"):
        progress.load(f)
    f.write_text('{"id": "q-a", "title": "A", "kind": "quest", "status": "finished"}\n')
    with pytest.raises(ValueError, match="progress.jsonl:1: status 'finished'"):
        progress.load(f)


def test_a_merge_takes_each_rows_edit_once():
    # Given a row edited on one branch and a row added on each, When the board merges, Then each row is there once, edited
    import progress_merge

    base = {"q-a": '{"id": "q-a", "status": "in progress"}'}
    ours = {**base, "q-b": '{"id": "q-b"}'}
    theirs = {"q-a": '{"id": "q-a", "status": "released"}', "q-c": '{"id": "q-c"}'}
    assert progress_merge.merge(base, ours, theirs) == (
        ['{"id": "q-a", "status": "released"}', '{"id": "q-b"}', '{"id": "q-c"}'], [])
    assert progress_merge.merge(base, {"q-a": '{"id": "q-a", "x": 1}'}, theirs)[1] == ["q-a"]
