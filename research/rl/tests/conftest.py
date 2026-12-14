"""The tests run on the CPU: CUDA is hidden from them (torch.manual_seed starts a CUDA context, which fails when the
host's GPU is full), so a busy GPU cannot fail a CPU test. A test that needs the GPU is marked `gpu` and runs with
`-m gpu`, which leaves CUDA visible."""
import os


def pytest_configure(config):
    config.addinivalue_line("markers", "gpu: needs the GPU; runs only with -m gpu, which leaves CUDA visible")
    if "gpu" not in (config.option.markexpr or ""):
        os.environ["CUDA_VISIBLE_DEVICES"] = ""


def pytest_collection_modifyitems(config, items):
    import pytest
    if "gpu" not in (config.option.markexpr or ""):
        for item in items:
            if "gpu" in item.keywords:
                item.add_marker(pytest.mark.skip(reason="needs the GPU: run with -m gpu"))
