import pytest

from app.integrations.mcp_client import validate_payload


def test_business_error_preserves_code_and_retryability():
    assert validate_payload({"ok": False, "error": {
        "code": "RESOURCE_NOT_FOUND", "retryable": False,
        "message": "internal details",
    }}) == {"ok": False, "error": {
        "code": "RESOURCE_NOT_FOUND", "retryable": False,
    }}


@pytest.mark.parametrize("payload", [
    None, {}, {"ok": True}, {"ok": True, "data": {}, "meta": None},
    {"ok": False, "error": {"code": "UNKNOWN", "retryable": False}},
    {"ok": False, "error": {"code": "INVALID_INPUT", "retryable": "false"}},
])
def test_invalid_payload_rejected(payload):
    with pytest.raises(ValueError):
        validate_payload(payload)


@pytest.mark.asyncio
async def test_unapproved_tool_rejected_before_settings_or_transport(monkeypatch):
    from app.integrations import mcp_client
    from fastapi import HTTPException
    from unittest.mock import Mock
    settings = Mock(side_effect=AssertionError("must not initialize settings"))
    monkeypatch.setattr(mcp_client, "get_settings", settings)
    with pytest.raises(HTTPException) as exc:
        await mcp_client.invoke_tool("search_assets", {}, headers={})
    assert exc.value.status_code == 403
    settings.assert_not_called()
