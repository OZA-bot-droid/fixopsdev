export const LOCATION_LABELS = Object.freeze({
  COMPLEX: "공동주택 단지", BUILDING: "동", UNIT: "세대", COMMON_AREA: "공용 공간",
  FACTORY: "공장", AREA: "작업 구역", LINE: "생산 라인", EQUIPMENT_LOCATION: "설비 설치 위치",
});
export const CHILD_TYPES = Object.freeze({
  COMPLEX: ["BUILDING", "COMMON_AREA"],
  BUILDING: ["UNIT", "COMMON_AREA"],
  FACTORY: ["AREA"],
  AREA: ["LINE"],
  LINE: ["EQUIPMENT_LOCATION"],
  UNIT: [], COMMON_AREA: [], EQUIPMENT_LOCATION: [],
});
export function allowedTypes(kind, parent) {
  if (parent) return parent.status === "ACTIVE" ? CHILD_TYPES[parent.locationType] || [] : [];
  return kind === "BUILDING" ? ["COMPLEX"] : kind === "FACTORY" ? ["FACTORY"] : [];
}
export function locationForest(items) {
  const nodes = new Map(items.map(item => [String(item.id), { ...item, children: [] }]));
  const roots = [];
  for (const node of nodes.values()) {
    const parent = nodes.get(String(node.parentId));
    if (!parent || node.parentId == null) { roots.push(node); continue; }
    const seen = new Set([String(node.id)]);
    let cursor = parent;
    while (cursor && !seen.has(String(cursor.id))) {
      seen.add(String(cursor.id));
      cursor = cursor.parentId == null ? null : nodes.get(String(cursor.parentId));
    }
    if (cursor) roots.push(node);
    else parent.children.push(node);
  }
  return roots;
}
