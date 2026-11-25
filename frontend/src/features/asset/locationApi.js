import api from "../../api/client";

const scope = (organizationId, complexId) => ({
  organizationId,
  ...(complexId != null ? { complexId } : {}),
});

export async function listLocations(organizationId, complexId, signal) {
  const { data } = await api.get("/locations", { params: scope(organizationId, complexId), signal });
  if (!Array.isArray(data)) throw new Error("INVALID_RESPONSE");
  return data;
}
export async function createLocation(organizationId, complexId, values) {
  const { data } = await api.post("/locations", { ...values, organizationId, complexId: complexId ?? null });
  return data;
}
export async function updateLocation(organizationId, complexId, id, values) {
  const { data } = await api.put(`/locations/${id}`, values, { params: scope(organizationId, complexId) });
  return data;
}
