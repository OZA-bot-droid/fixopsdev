"""Unregistered read-only WorkOrder adapter. Authorization remains downstream."""
from datetime import datetime
import os
from typing import Literal
import httpx
from pydantic import BaseModel, ConfigDict, Field
from app.core.delegation import DelegatedContext

Status = Literal["REPORTED","ASSIGNED","IN_PROGRESS","COMPLETED","REJECTED","CANCELLED"]
Priority = Literal["LOW","MEDIUM","HIGH","URGENT"]

class DetailArguments(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    workOrderId: int = Field(gt=0, le=2**63-1)

class SearchArguments(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")
    title: str = Field(default="",max_length=100)
    status: Status | None = None
    priority: Priority | None = None
    assetId: int | None = Field(default=None,gt=0,le=2**63-1)
    limit: int = Field(default=10,ge=1,le=50)

class MyWorkOrdersArguments(SearchArguments):
    """Only search filters; identity and scope come from delegated context."""


class WorkOrderToolError(RuntimeError):
    pass

def _row(value, context):
    def positive(v):
        return type(v) is int and 0<v<=2**63-1
    if not isinstance(value,dict):
        raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
    if (not all(positive(value.get(k)) for k in ("id","organizationId","locationId"))
        or value["organizationId"]!=context.organization_id
        or value.get("complexId")!=context.complex_id
        or (context.complex_id is not None and not positive(value.get("complexId")))
        or value.get("status") not in ("REPORTED","ASSIGNED","IN_PROGRESS","COMPLETED","REJECTED","CANCELLED")
        or value.get("priority") not in ("LOW","MEDIUM","HIGH","URGENT")
        or not isinstance(value.get("title"),str) or len(value["title"])>200):
        raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
    fields=("id","organizationId","locationId","title","status","priority","createdAt","updatedAt")
    result={k:value.get(k) for k in fields}
    result["complexId"]=context.complex_id
    for k in ("assetId",):
        v=value.get(k)
        if v is not None and not positive(v): raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        result[k]=v
    for k in ("createdAt","updatedAt"):
        v=result[k]
        try:
            if not isinstance(v,str) or len(v)>40 or datetime.fromisoformat(v.replace("Z","+00:00")).tzinfo is None: raise ValueError()
        except ValueError:
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE") from None
    # Deliberately exclude reporter/assignee IDs, free-text descriptions,
    # related orders and booking details from the initial LLM projection.
    return result

class WorkOrderRestAdapter:
    def __init__(self,base_url=None,transport=None):
        self.base_url=(base_url or os.getenv("WORKORDER_SERVICE_URL","http://workorder:8083")).rstrip("/")
        self.transport=transport

    async def _get(self,path,context,params=None):
        try:
            async with httpx.AsyncClient(timeout=5,follow_redirects=False,transport=self.transport) as client:
                response=await client.get(self.base_url+path,params=params,headers=context.authorization_headers())
            if response.status_code in (401,403): raise WorkOrderToolError("ORG_ACCESS_DENIED")
            if response.status_code==404: raise WorkOrderToolError("RESOURCE_NOT_FOUND")
            if response.status_code!=200: raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
            payload=response.json()
            if not isinstance(payload,dict) or payload.get("success") is not True or not isinstance(payload.get("data"),dict):
                raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
            return payload["data"]
        except (httpx.HTTPError,ValueError):
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE") from None

    async def get_work_order(self,arguments:DetailArguments,context:DelegatedContext):
        # The detail endpoint authorizes against the stored resource and assignee.
        row=_row(await self._get(f"/work-orders/{arguments.workOrderId}",context),context)
        if row["id"]!=arguments.workOrderId: raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        return row

    async def search_work_orders(self,arguments:SearchArguments,context:DelegatedContext):
        # ADMIN-only downstream endpoint, never fall back to /my on denial.
        params={**context.scope_params(),"page":0,"size":arguments.limit}
        for key,value in arguments.model_dump(exclude_none=True,exclude={"limit"}).items():
            if value!="": params[key]=value
        data=await self._get("/work-orders",context,params)
        rows=data.get("content")
        if (not isinstance(rows,list) or len(rows)>arguments.limit
            or type(data.get("number")) is not int or data["number"]!=0
            or type(data.get("totalElements")) is not int or data["totalElements"]<len(rows)):
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        rows=[_row(row,context) for row in rows]
        if len({r["id"] for r in rows})!=len(rows): raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        for r in rows:
            if any(getattr(arguments,k) is not None and r[k]!=getattr(arguments,k) for k in ("status","priority","assetId")):
                raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        return {"items":rows,"count":len(rows),"truncated":data["totalElements"]>len(rows)}

    async def get_my_work_orders(self,arguments:MyWorkOrdersArguments,context:DelegatedContext):
        """TECHNICIAN-only downstream route; never substitute the admin list."""
        if not isinstance(arguments, MyWorkOrdersArguments):
            raise WorkOrderToolError("INVALID_INPUT")
        params={**context.scope_params(),"page":0,"size":arguments.limit}
        for key,value in arguments.model_dump(exclude_none=True,exclude={"limit"}).items():
            if value!="": params[key]=value
        data=await self._get("/work-orders/my",context,params)
        rows=data.get("content")
        if (not isinstance(rows,list) or len(rows)>arguments.limit
            or type(data.get("number")) is not int or data["number"]!=0
            or type(data.get("totalElements")) is not int or data["totalElements"]<len(rows)):
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        # The downstream role check and repository predicate bind assignedTo to
        # the authenticated member. DelegatedContext does not authenticate a
        # member ID; never infer it from unverified JWT claims or response rows.
        # Require a valid assignee in every row before projecting it away.
        if any(not isinstance(r,dict) or "complexId" not in r
               or type(r.get("assignedTo")) is not int
               or not 0<r["assignedTo"]<=2**63-1 for r in rows):
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        if len({r["assignedTo"] for r in rows})>1:
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        items=[_row(r,context) for r in rows]
        if len({r["id"] for r in items})!=len(items):
            raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        for r in items:
            if any(getattr(arguments,k) is not None and r[k]!=getattr(arguments,k)
                   for k in ("status","priority","assetId")):
                raise WorkOrderToolError("DEPENDENCY_UNAVAILABLE")
        return {"items":items,"count":len(items),"truncated":data["totalElements"]>len(items)}
