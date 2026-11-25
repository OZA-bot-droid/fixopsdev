import { createContext, useContext, useState } from "react";
import { useAuth } from "./AuthProvider";

const Context = createContext(null);
const roles = new Set(["ADMIN", "TECHNICIAN", "USER"]);

function OrganizationScope({ children }) {
  const { user } = useAuth();
  const [selectedId, setSelectedId] = useState(null);
  const [selectionMade, setSelectionMade] = useState(false);
  const memberships = (Array.isArray(user?.memberships) ? user.memberships : [])
    .filter(m => m?.organizationId != null && m?.membershipId != null && roles.has(m.role));
  const active = selectionMade
    ? memberships.find(m => String(m.organizationId) === selectedId) ?? null
    : memberships.length === 1 ? memberships[0] : null;

  function selectOrganization(id) {
    const value = String(id ?? "");
    if (value && !memberships.some(m => String(m.organizationId) === value)) return false;
    setSelectedId(value || null);
    setSelectionMade(true);
    return true;
  }

  return <Context.Provider value={{
    memberships,
    activeOrganizationId: active?.organizationId ?? null,
    activeMembershipId: active?.membershipId ?? null,
    activeRole: active?.role ?? null,
    selectOrganization,
  }}>{children}</Context.Provider>;
}

export function OrganizationProvider({ children }) {
  const { user, loggedIn } = useAuth();
  return <OrganizationScope key={loggedIn ? String(user?.id) : "anonymous"}>{children}</OrganizationScope>;
}
export function useOrganization() {
  const value = useContext(Context);
  if (!value) throw new Error("OrganizationProvider required");
  return value;
}
