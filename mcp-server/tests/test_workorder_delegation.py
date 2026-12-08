import httpx
import pytest
from pydantic import ValidationError
from app.core.delegation import DelegatedContext
from app.tools.workorder import DetailArguments,SearchArguments,WorkOrderRestAdapter,WorkOrderToolError

CTX=DelegatedContext("fixture",20,30)
def row(**changes):
    return dict(id=4,organizationId=20,complexId=30,locationId=5,assetId=6,title="Pump",
        status="ASSIGNED",priority="HIGH",createdAt="2026-12-09T00:00:00Z",updatedAt="2026-12-09T00:00:00Z") | changes

def adapter(data,status=200,requests=None):
    def handle(request):
        if requests is not None: requests.append(request)
        return httpx.Response(status,json={"success":True,"data":data},headers={"Location":"/other"})
    return WorkOrderRestAdapter("http://workorder",httpx.MockTransport(handle))

@pytest.mark.asyncio
async def test_detail_projection_and_jwt():
    requests=[]
    result=await adapter(row(reportedBy=8,assignedTo=9,description="private",bookingSummary={"private":True}),requests=requests).get_work_order(DetailArguments(workOrderId=4),CTX)
    assert result["id"]==4
    assert not {"reportedBy","assignedTo","description","bookingSummary"} & result.keys()
    assert requests[0].url.path=="/work-orders/4"
    assert requests[0].headers["Authorization"]=="Bearer fixture"
    assert "X-FixOps-MCP-Key" not in requests[0].headers

@pytest.mark.asyncio
@pytest.mark.parametrize("changes",[{"id":5},{"id":True},{"organizationId":21},{"complexId":31},{"status":"UNKNOWN"},{"createdAt":"invalid"}])
async def test_detail_rejects_invalid_data(changes):
    with pytest.raises(WorkOrderToolError,match="DEPENDENCY_UNAVAILABLE"):
        await adapter(row(**changes)).get_work_order(DetailArguments(workOrderId=4),CTX)

@pytest.mark.asyncio
@pytest.mark.parametrize("status,code",[(403,"ORG_ACCESS_DENIED"),(404,"RESOURCE_NOT_FOUND"),(307,"DEPENDENCY_UNAVAILABLE"),(503,"DEPENDENCY_UNAVAILABLE")])
async def test_no_fallback(status,code):
    requests=[]
    with pytest.raises(WorkOrderToolError,match=code):
        await adapter(row(),status,requests).get_work_order(DetailArguments(workOrderId=4),CTX)
    assert len(requests)==1

@pytest.mark.asyncio
async def test_search_bounded_and_exact_scope():
    requests=[]
    result=await adapter({"content":[row()],"number":0,"totalElements":3},requests=requests).search_work_orders(SearchArguments(assetId=6,status="ASSIGNED",limit=1),CTX)
    assert result["count"]==1 and result["truncated"]
    assert requests[0].url.path=="/work-orders"
    assert dict(requests[0].url.params)=={"organizationId":"20","complexId":"30","page":"0","size":"1","assetId":"6","status":"ASSIGNED"}

@pytest.mark.asyncio
@pytest.mark.parametrize("data",[{"content":[row(),row()],"number":0,"totalElements":2},{"content":[row(complexId=31)],"number":0,"totalElements":1},{"content":[row()],"number":1,"totalElements":1}])
async def test_search_invalid_page(data):
    with pytest.raises(WorkOrderToolError,match="DEPENDENCY_UNAVAILABLE"):
        await adapter(data).search_work_orders(SearchArguments(),CTX)

def test_scope_not_model_controlled():
    with pytest.raises(ValidationError): SearchArguments(complexId=31)
    with pytest.raises(ValidationError): DetailArguments(workOrderId=True)
