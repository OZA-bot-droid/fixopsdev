import test from "node:test";
import assert from "node:assert/strict";
import {allowsBusinessRoute,allowsAdminOperation,staffOperation,allowsBuildingOnboarding} from "./businessPermissionPolicy.mjs";
const s=(grants=[],extra={})=>({activeRole:"ADMIN",activeOrganizationId:"1",activeOrganizationKind:"BUILDING",activeComplexId:"2",adminKind:"DELEGATED",hasAdminPermission:(code,id=null)=>grants.includes(code+":"+id),...extra});
test("exact scope and read admission",()=>{for(const [p,c] of [["/asset","ASSET_READ"],["/workorder","WORKORDER_READ"],["/booking","BOOKING_READ"],["/roster","ROSTER_READ"],["/households/manage","HOUSEHOLD_READ"]]){assert.equal(allowsBusinessRoute(s([c+":2"]),p),true);assert.equal(allowsBusinessRoute(s([c+":3"]),p),false);assert.equal(allowsBusinessRoute(s([c+":null"]),p),false)}});
test("owner only operations and loading fail closed",()=>{assert.equal(allowsBusinessRoute(s(),"/audit"),false);assert.equal(allowsBusinessRoute(s([],{adminKind:"OWNER"}),"/audit"),true);assert.equal(allowsBusinessRoute(s([],{adminKind:"OWNER",adminPermissionsLoading:true}),"/audit"),false)});
test("factory and nonadmin admission preserved",()=>{assert.equal(allowsBusinessRoute(s(["BOOKING_READ:null"],{activeOrganizationKind:"FACTORY",activeComplexId:null}),"/booking"),true);assert.equal(allowsBusinessRoute(s([],{activeRole:"USER"}),"/booking"),true);assert.equal(allowsAdminOperation(s(["ASSET_WRITE:2"],{adminPermissionsError:"offline"}),"ASSET_WRITE"),false)});


test("individual admin operations are independent and fail closed",()=>{assert.equal(staffOperation({role:"ADMIN",hasOperation:c=>c==="BOOKING_READ"},"BOOKING_WRITE"),false);assert.equal(staffOperation({role:"ADMIN",hasOperation:c=>c==="WORKORDER_ASSIGN"},"WORKORDER_ASSIGN"),true);assert.equal(staffOperation({role:"ADMIN"},"HOUSEHOLD_RESET"),false);assert.equal(staffOperation({role:"TECHNICIAN"},"BOOKING_WRITE"),true)});

test("building onboarding requires live owner and exact eligible organization",()=>{const owner=s([],{adminKind:"OWNER"});assert.equal(allowsBuildingOnboarding(owner,new Set(["1"])),true);assert.equal(allowsBuildingOnboarding(owner,new Set(["2"])),false);assert.equal(allowsBuildingOnboarding(s(),new Set(["1"])),false);assert.equal(allowsBuildingOnboarding({...owner,adminPermissionsError:"offline"},new Set(["1"])),false)});
