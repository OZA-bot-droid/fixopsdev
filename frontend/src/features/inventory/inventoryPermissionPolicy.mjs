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
  if (partCapabilities(scope).modes.length) keys.push("receive");
  const usage=usageCapabilities(scope);
  if (usage.read || usage.write) keys.push("usage");
  if (has("STOCK_READ")) keys.push("history");
  if (has("PART_REQUEST_READ")) keys.push("requests");
  return keys;
}
export const canAccessInventory = scope => inventoryTabKeys(scope).length > 0;

export function partCapabilities(scope) {
  const enabled = scope?.activeOrganizationId != null && scope.activeRole === "ADMIN"
    && !scope.adminPermissionsLoading && !scope.adminPermissionsError
    && typeof scope.hasAdminPermission === "function";
  const has = code => Boolean(enabled && scope.hasAdminPermission(code));
  const read=has("PART_READ"), write=has("PART_WRITE"), stock=has("STOCK_WRITE"),
    history=has("STOCK_READ"), requests=has("PART_REQUEST_READ");
  const modes=[];
  if(write)modes.push("new");
  if(read&&(write||stock))modes.push("existing");
  return {read,write,stock,history,requests,modes};
}
export function canSavePartForm(c, {mode,quantity,changes=false,requestLinked=false}) {
  if(!c.modes.includes(mode)||!Number.isInteger(quantity)||quantity<0)return false;
  if(quantity>0&&!c.stock)return false;
  if(changes&&!c.write)return false;
  if(requestLinked&&(!c.requests||!c.stock||quantity<=0))return false;
  return mode==="new" ? c.write : quantity>0||changes;
}

export function usageCapabilities(scope) {
  const part=partCapabilities(scope);
  const technician=scope?.activeRole==="TECHNICIAN" && scope.activeOrganizationId!=null;
  const admin=scope?.activeRole==="ADMIN";
  const workOrders=technician || Boolean(admin && !scope.adminPermissionsLoading && !scope.adminPermissionsError
    && typeof scope.hasAdminPermission==="function"
    && (scope.activeOrganizationKind==="FACTORY" || scope.activeComplexId!=null)
    && scope.hasAdminPermission("WORKORDER_READ",scope.activeComplexId??null));
  return {read:technician||part.history,write:technician||(part.read&&part.stock),workOrders,returnOwn:technician};
}
export function canReturnOwnUsage(usage,memberId,capabilities) {
  return Boolean(capabilities?.returnOwn && memberId!=null && usage?.usedById!=null
    && String(memberId)===String(usage.usedById) && Number(usage.returnable)>0);
}
