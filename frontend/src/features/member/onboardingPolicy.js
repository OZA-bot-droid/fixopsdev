// Use all active memberships, never the currently selected organization alone.
export function canApplyOrganization(user) {
  if (!user || user.platformAdmin || user.emailVerified !== true) return false;
  const roles = (user.memberships ?? []).map(m => m.role);
  return roles.includes("ADMIN") || !roles.some(role => role === "USER" || role === "TECHNICIAN");
}

const targets = Object.freeze({
  resident: "/residents/enroll",
  member: "/organizations/join",
  organization: "/organizations/apply",
  invitation: "/organizations/join",
});
export function onboardingIntent(search) {
  const value = new URLSearchParams(search).get("onboarding");
  return Object.hasOwn(targets, value) ? value : "";
}
export function onboardingQuery(intent) {
  return Object.hasOwn(targets, intent) ? "?onboarding=" + intent : "";
}
export function onboardingDestination(user, intent) {
  if (!user || !Object.hasOwn(targets, intent)) return "/member";
  if (user.emailVerified !== true) return "/email-verification" + onboardingQuery(intent);
  if (intent === "organization" && !canApplyOrganization(user)) return "/organizations/join";
  return targets[intent];
}
