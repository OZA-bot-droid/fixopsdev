import test from "node:test";
import assert from "node:assert/strict";
import { onboardingIntent, onboardingQuery, onboardingIntentForLocation, onboardingDestination } from "./onboardingPolicy.js";

const personal = { accountType: "PERSONAL", platformAdmin: false, emailVerified: true, memberships: [] };
test("verified personal accounts reach the selected onboarding route", () => {
  assert.equal(onboardingDestination(personal, "organization"), "/organizations/apply");
  assert.equal(onboardingDestination(personal, "member"), "/organizations/join");
  assert.equal(onboardingDestination(personal, "invitation"), "/organizations/apply");
});
test("unverified personal accounts preserve onboarding intent", () => {
  for (const intent of ["organization", "member", "invitation"]) {
    assert.equal(onboardingDestination({...personal, emailVerified: false}, intent), "/email-verification?onboarding=" + intent);
  }
});
test("protected route redirects infer only allowlisted intents", () => {
  assert.equal(onboardingIntentForLocation("/organizations/join/"), "member");
  assert.equal(onboardingIntentForLocation("/organizations/apply"), "organization");
  assert.equal(onboardingIntentForLocation("/organizations/apply", "?onboarding=invitation"), "invitation");
  assert.equal(onboardingIntentForLocation("/email-verification", "?onboarding=member"), "member");
  assert.equal(onboardingIntentForLocation("/workorder", "?onboarding=member"), "");
  assert.equal(onboardingIntentForLocation("/email-verification", "?onboarding=https://example.org"), "");
});
test("household, platform and affiliated accounts cannot enter personal onboarding", () => {
  for (const intent of ["organization", "member", "invitation"]) {
    for (const user of [null, {...personal, accountType:"HOUSEHOLD"}, {...personal, platformAdmin:true}, {...personal, platformAdmin:true, emailVerified:false}, {...personal, memberships:[{role:"ADMIN"}]}, {...personal, accountType:"UNKNOWN"}]) {
      assert.equal(onboardingDestination(user, intent), "/member");
    }
  }
});
test("unknown intents never become redirect destinations", () => {
  for (const intent of ["", "https://example.org", "//example.org", "constructor", "__proto__"]) {
    assert.equal(onboardingQuery(intent), "");
    assert.equal(onboardingDestination(personal, intent), "/member");
  }
  assert.equal(onboardingIntent("?onboarding=member"), "member");
});
