import httpx

from agent.copilot import model_answers


def test_the_model_answers_only_when_its_model_list_does() -> None:
    asked: list[str] = []

    def answering(status: int):
        def get(url: str, **_: object) -> httpx.Response:
            asked.append(url)
            return httpx.Response(status)

        return get

    def down(url: str, **_: object) -> httpx.Response:
        raise httpx.ConnectError("refused")

    assert model_answers("http://model:8000/v1/", "none", answering(200))
    assert asked == ["http://model:8000/v1/models"]
    assert not model_answers("http://model:8000/v1", "none", answering(503))
    assert not model_answers("http://model:8000/v1", "none", down)
