// Tab admission is deliberately conservative until mixed-action screens are split.
export function inventoryTabKeys(scope) {
  if (scope?.activeOrganizationId == null) return [];
  if (scope.activeRole === "TECHNICIAN") return ["use","request","usages"];
  if (scope.activeRole !== "ADMIN" || scope.adminPermissionsLoading || scope.adminPermissionsError
      || typeof scope.hasAdminPermission !== "function") return [];
  const has = code => scope.hasAdminPermission(code);
  const keys = [];
  // Existing screens still perform these auxiliary reads and writes.
  if (has("PART_READ")) keys.push("list");
  if (has("PART_READ") && has("PART_WRITE") && has("STOCK_WRITE")) keys.push("receive");
  if (has("PART_READ") && has("STOCK_READ") && has("STOCK_WRITE")
      && scope.hasAdminPermission("WORKORDER_READ",scope.activeComplexId ?? null)) keys.push("usage");
  if (has("STOCK_READ")) keys.push("history");
  if (has("PART_REQUEST_READ")) keys.push("requests");
  return keys;
}
export const canAccessInventory = scope => inventoryTabKeys(scope).length > 0;
