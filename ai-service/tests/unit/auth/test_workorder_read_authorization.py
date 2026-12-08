import json
from types import SimpleNamespace
from unittest.mock import AsyncMock
import httpx
import pytest
from fastapi import HTTPException
from app.api.dependencies import authorization as auth
from app.integrations import workorder_authorization as resource
from app.schemas.auth import VerifiedUserContext

ADMIN=VerifiedUserContext(member_id=1,organization_id=2,role="ADMIN")
TECH=VerifiedUserContext(member_id=1,organization_id=2,role="TECHNICIAN")

def setup(monkeypatch, status=200, changes=None, *, key="x"*43, complex_id=3, user=TECH):
    requests=[]
    data=dict(allowed=True,memberId=1,organizationId=2,complexId=complex_id,
              role=user.role,workOrderIds=[81,82]) | (changes or {})
    def handle(request):
        requests.append(request)
        return httpx.Response(status,json={"success":True,"data":data},headers={"Location":"/fallback"})
    real=httpx.AsyncClient
    monkeypatch.setattr(resource.httpx,"AsyncClient",lambda **kw: real(transport=httpx.MockTransport(handle),**kw))
    monkeypatch.setattr(resource,"get_settings",lambda:SimpleNamespace(
        ai_workorder_read_key=key,workorder_service_url="http://workorder:8083",workorder_auth_timeout_seconds=5))
    return requests

@pytest.mark.asyncio
@pytest.mark.parametrize("user,complex_id",[(ADMIN,3),(TECH,3),(ADMIN,None)])
async def test_exact_batch_transport(monkeypatch,user,complex_id):
    requests=setup(monkeypatch,user=user,complex_id=complex_id)
    await resource.authorize_workorder_items(user=user,complex_id=complex_id,access_token="fixture",work_order_ids=[81,82])
    assert len(requests)==1
    req=requests[0]
    assert req.method=="POST" and req.url.path=="/internal/work-orders/read-check"
    assert req.headers["Authorization"]=="Bearer fixture"
    assert req.headers["X-FixOps-Service-Key"]=="x"*43
    assert req.headers["X-FixOps-Service"]=="ai"
    assert json.loads(req.content)=={"organizationId":2,"complexId":complex_id,"workOrderIds":[81,82]}

@pytest.mark.asyncio
@pytest.mark.parametrize("changes,expected",[
    ({"allowed":False},403),({"allowed":1},503),({"memberId":9},403),
    ({"organizationId":9},403),({"complexId":9},403),({"role":"ADMIN"},403),
    ({"workOrderIds":[81]},403),({"workOrderIds":[82,81]},403),
    ({"workOrderIds":[81,82,83]},403),({"workOrderIds":[81,81]},403),
    ({"workOrderIds":[True,82]},503),({"memberId":True},503)])
async def test_forged_response_denied(monkeypatch,changes,expected):
    setup(monkeypatch,changes=changes)
    with pytest.raises(HTTPException) as exc:
        await resource.authorize_workorder_items(user=TECH,complex_id=3,access_token="fixture",work_order_ids=[81,82])
    assert exc.value.status_code==expected

@pytest.mark.asyncio
@pytest.mark.parametrize("status,expected",[(401,401),(403,403),(404,403),(201,503),(302,503),(307,503),(429,503),(503,503)])
async def test_no_redirect_or_fallback(monkeypatch,status,expected):
    requests=setup(monkeypatch,status=status)
    with pytest.raises(HTTPException) as exc:
        await resource.authorize_workorder_items(user=TECH,complex_id=3,access_token="fixture",work_order_ids=[81,82])
    assert exc.value.status_code==expected and len(requests)==1

@pytest.mark.asyncio
@pytest.mark.parametrize("ids",[[],[True],[0],[81,81],[2**63],list(range(1,102))])
async def test_invalid_batch_no_network(monkeypatch,ids):
    requests=setup(monkeypatch)
    with pytest.raises(HTTPException) as exc:
        await resource.authorize_workorder_items(user=TECH,complex_id=3,access_token="fixture",work_order_ids=ids)
    assert exc.value.status_code==422 and not requests

@pytest.mark.asyncio
@pytest.mark.parametrize("key",["","short","REPLACE_"+"x"*43])
async def test_invalid_key_fails_closed(monkeypatch,key):
    requests=setup(monkeypatch,key=key)
    with pytest.raises(HTTPException) as exc:
        await resource.authorize_workorder_items(user=TECH,complex_id=3,access_token="fixture",work_order_ids=[81,82])
    assert exc.value.status_code==503 and not requests

@pytest.mark.asyncio
async def test_admin_scope_is_independent(monkeypatch):
    monkeypatch.setattr(auth,"get_settings",lambda:SimpleNamespace(ai_authz_key="a"*43))
    decision={"success":True,"data":{"allowed":True,"memberId":1,"membershipId":4,
        "organizationId":2,"complexId":3,"role":"ADMIN","accountType":"PERSONAL",
        "organizationKind":"BUILDING","adminKind":"OWNER","operation":"WORKORDER_ADMIN_READ"}}
    call=AsyncMock(return_value=httpx.Response(200,json=decision))
    monkeypatch.setattr(auth,"_request_member_authorization",call)
    await auth.authorize_workorder_admin_read(user=ADMIN,complex_id=3,access_token="fixture")
    call.assert_awaited_once_with(access_token="fixture",organization_id=2,complex_id=3,workorder_admin_read=True)
    with pytest.raises(HTTPException) as exc:
        await auth.authorize_workorder_admin_read(user=TECH,complex_id=3,access_token="fixture")
    assert exc.value.status_code==403 and call.await_count==1
    decision["data"]["operation"]="WORKORDER_READ"
    call.return_value=httpx.Response(200,json=decision)
    with pytest.raises(HTTPException) as exc:
        await auth.authorize_workorder_admin_read(user=ADMIN,complex_id=3,access_token="fixture")
    assert exc.value.status_code==403
