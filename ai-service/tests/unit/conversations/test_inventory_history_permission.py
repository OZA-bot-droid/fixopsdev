import pytest
from unittest.mock import AsyncMock
from fastapi import HTTPException
from app.conversations.access import (
    referenced_document_ids, message_is_accessible, mask_inaccessible_messages,
    filter_history_messages, require_inventory_sources, require_document_sources,
    _INVENTORY_READ,
)
from app.api.dependencies import authorization
from app.schemas.auth import VerifiedUserContext

MARKER={"kind":"inventory_read"}
USER=VerifiedUserContext(member_id=1,organization_id=2,role="ADMIN")

def test_inventory_history_is_conservatively_hidden():
    message={"role":"assistant","content":"private stock","sources":[MARKER]}
    assert referenced_document_ids([message])=={_INVENTORY_READ}
    assert not message_is_accessible(message,set())
    assert filter_history_messages([{"role":"user","content":"stock"},message],set())==[]
    assert "private stock" not in mask_inaccessible_messages([message],set())[0]["content"]
    assert mask_inaccessible_messages([message],{_INVENTORY_READ})[0]["sources"]==[]

@pytest.mark.asyncio
async def test_inventory_marker_requires_only_inventory_permission(monkeypatch):
    check=AsyncMock(side_effect=HTTPException(status_code=403))
    document=AsyncMock()
    monkeypatch.setattr(authorization,"authorize_inventory_read",check)
    monkeypatch.setattr(authorization,"authorize_document_management",document)
    await require_document_sources(USER,3,"fixture",[MARKER])
    document.assert_not_awaited()
    with pytest.raises(HTTPException) as exc:
        await require_inventory_sources(USER,3,"fixture",[MARKER])
    assert exc.value.status_code==403
    check.assert_awaited_once_with(user=USER,complex_id=3,access_token="fixture")
