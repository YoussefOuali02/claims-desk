import pytest

from claimsai.config import Settings


@pytest.mark.parametrize("environment, mode", [
    ({}, "off"),
    ({"AI_MODE": ""}, "off"),
    ({"ANTHROPIC_API_KEY": "key"}, "claude"),
    ({"AI_MODE": "fake", "ANTHROPIC_API_KEY": "key"}, "fake"),
    ({"AI_MODE": "off", "ANTHROPIC_API_KEY": "key"}, "off"),
])
def test_the_mode_follows_the_key_unless_it_is_set(environment, mode):
    assert Settings.from_environment(environment).mode == mode


def test_an_unknown_mode_stops_the_service_at_once():
    with pytest.raises(ValueError, match="AI_MODE"):
        Settings.from_environment({"AI_MODE": "fke"})


def test_the_model_can_be_chosen():
    assert Settings.from_environment({}).model == "claude-opus-5-6"
    assert Settings.from_environment({"AI_MODEL": "claude-sonnet-5-6"}).model == "claude-sonnet-5-6"
    assert Settings.from_environment({"AI_MODEL": ""}).model == "claude-opus-5-6"
