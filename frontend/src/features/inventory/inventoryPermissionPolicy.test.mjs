import test from "node:test";
import assert from "node:assert/strict";
import {inventoryTabKeys,canAccessInventory} from "./inventoryPermissionPolicy.mjs";
const scope=(permissions=[],extra={})=>({activeRole:"ADMIN",activeOrganizationId:20,activeComplexId:30,hasAdminPermission:(code,complex=null)=>permissions.includes(complex===null?code:code+":"+complex),...extra});
test("no grants or unavailable grants deny access",()=>{
 assert.equal(canAccessInventory(scope()),false);
 assert.equal(canAccessInventory(scope(["PART_READ"],{adminPermissionsLoading:true})),false);
 assert.equal(canAccessInventory(scope(["PART_READ"],{adminPermissionsError:"offline"})),false);
});
test("only permitted tabs",()=>{
 assert.deepEqual(inventoryTabKeys(scope(["PART_READ"])),["list"]);
 assert.deepEqual(inventoryTabKeys(scope(["STOCK_READ"])),["history"]);
 assert.deepEqual(inventoryTabKeys(scope(["PART_REQUEST_READ"])),["requests"]);
 assert.deepEqual(inventoryTabKeys(scope(["PART_READ","PART_WRITE","STOCK_WRITE"])),["list","receive"]);
});
test("usage requires current complex workorder read until picker is separated",()=>{
 const grants=["PART_READ","STOCK_READ","STOCK_WRITE","WORKORDER_READ:30"];
 assert.ok(inventoryTabKeys(scope(grants)).includes("usage"));
 assert.ok(!inventoryTabKeys(scope(grants,{activeComplexId:31})).includes("usage"));
});
test("technician preserved and users denied",()=>{
 assert.deepEqual(inventoryTabKeys(scope([],{activeRole:"TECHNICIAN"})),["use","request","usages"]);
 assert.deepEqual(inventoryTabKeys(scope([],{activeRole:"USER"})),[]);
 assert.deepEqual(inventoryTabKeys(scope(["PART_READ"],{activeOrganizationId:null})),[]);
});
