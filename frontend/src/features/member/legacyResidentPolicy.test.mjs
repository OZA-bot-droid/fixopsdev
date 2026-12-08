import { test } from "node:test";
import assert from "node:assert/strict";
import { legacyMutationAllowed } from "./legacyResidentPolicy.mjs";
test("only explicit server permission enables legacy issuance and approvals", () => {
  assert.equal(legacyMutationAllowed({legacyEnrollmentEnabled:true,householdAuthEnabled:false}),true);
  for(const policy of [null,undefined,{}, {legacyEnrollmentEnabled:false,householdAuthEnabled:true},{legacyEnrollmentEnabled:"true"},{legacyEnrollmentEnabled:1}]) assert.equal(legacyMutationAllowed(policy),false);
});
