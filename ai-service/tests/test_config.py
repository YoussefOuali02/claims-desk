import pytest

from claimsai.config import Settings


@pytest.mark.parametrize("environment, mode", [
    ({}, "off"),
    ({"AI_MODE": ""}, "off"),
    ({"ANTHROPIC_API_KEY": "key"}, "claude"),
    ({"AI_MODE": "fake", "ANTHROPIC_API_KEY": "key"}, "fake"),
    ({"AI_MODE": "off", "ANTHROPIC_API_KEY": "key"}, "off"),
    ({"GEMINI_API_KEY": "key"}, "gemini"),
    ({"GEMINI_API_KEY": "key", "ANTHROPIC_API_KEY": "key"}, "claude"),
    ({"GEMINI_API_KEY": "key", "ANTHROPIC_API_KEY": "key", "AI_MODE": "gemini"}, "gemini"),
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


def test_gemini_has_its_own_default_model():
    assert Settings.from_environment({"GEMINI_API_KEY": "key"}).model == "gemini-3.5-flash-lite"
    assert Settings.from_environment({"GEMINI_API_KEY": "key", "AI_MODEL": "gemini-3.6-flash"}).model == "gemini-3.6-flash"


def test_gemini_mode_without_a_key_stops_the_service_at_once():
    with pytest.raises(ValueError, match="GEMINI_API_KEY"):
        Settings.from_environment({"AI_MODE": "gemini"})


def test_the_key_is_not_shown_when_the_settings_are_printed():
    assert "secret-key" not in repr(Settings.from_environment({"GEMINI_API_KEY": "secret-key"}))
