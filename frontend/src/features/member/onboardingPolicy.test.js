import { test } from "node:test";
import assert from "node:assert/strict";
import { canApplyOrganization, onboardingIntent, onboardingQuery, onboardingDestination } from "./onboardingPolicy.js";

const user=(...roles)=>({emailVerified:true,memberships:roles.map(role=>({role}))});
test("only verified unaffiliated members or existing organization admins may apply",()=>{
  assert.equal(canApplyOrganization(user()),true);
  assert.equal(canApplyOrganization(user("USER")),false);
  assert.equal(canApplyOrganization(user("TECHNICIAN")),false);
  assert.equal(canApplyOrganization(user("USER","TECHNICIAN")),false);
  assert.equal(canApplyOrganization(user("USER","ADMIN")),true);
  assert.equal(canApplyOrganization({...user(),platformAdmin:true}),false);
  assert.equal(canApplyOrganization({...user(),emailVerified:false}),false);
});
test("onboarding intent is a closed allowlist, not an open redirect or role grant",()=>{
  assert.equal(onboardingIntent("?onboarding=invitation"),"invitation");
  assert.equal(onboardingIntent("?onboarding=https://example.com"),"");
  assert.equal(onboardingIntent("?onboarding=constructor"),"");
  assert.equal(onboardingQuery("resident"),"?onboarding=resident");
  assert.equal(onboardingDestination(user("USER"),"organization"),"/organizations/join");
  assert.equal(onboardingDestination(user(),"organization"),"/organizations/apply");
  assert.equal(onboardingDestination({...user(),emailVerified:false},"invitation"),"/email-verification?onboarding=invitation");
  assert.equal(onboardingDestination(user("TECHNICIAN"),"invitation"),"/organizations/join");
  assert.equal(onboardingDestination(user(),"https://example.com"),"/member");
});
