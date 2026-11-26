// Use all active memberships, never the currently selected organization alone.
export function canApplyOrganization(user) {
  if (!user || user.platformAdmin || user.emailVerified !== true) return false;
  const roles = (user.memberships ?? []).map(m => m.role);
  return roles.includes("ADMIN") || !roles.some(role => role === "USER" || role === "TECHNICIAN");
}
