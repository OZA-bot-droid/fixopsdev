import { useEffect, useId, useState } from "react";
import api, { unwrap } from "../../api/client";
import { explainError } from "../../api/errors";
import { Alert, Button, Field, Modal } from "../../components/ui";
import { householdId, parseRosterCandidates, initialRosterSelection, selectedRosterCandidate } from "./householdRosterSelection.mjs";

// Mounted only while open; closing or switching organization discards all candidate data.
export default function HouseholdRosterCandidateModal({ base, target, onClose }) {
  const group = useId();
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState({ loading: true, error: "", data: null });
  const [selected, setSelected] = useState("");
  const memberId = target.member_id;
  useEffect(() => {
    const controller = new AbortController();
    setState({ loading: true, error: "", data: null });
    setSelected("");
    async function load() {
      try {
        const id = householdId(memberId);
        const raw = unwrap(await api.get(`${base}/${id}/roster-candidates`, { signal: controller.signal }));
        const data = parseRosterCandidates(raw, id);
        if (controller.signal.aborted) return;
        setState({ loading: false, error: "", data });
        setSelected(initialRosterSelection(data));
      } catch (error) {
        if (controller.signal.aborted) return;
        setState({ loading: false, error: error?.message === "INVALID_RESPONSE" ? "명부 응답 형식이 올바르지 않습니다." : explainError(error), data: null });
      }
    }
    load();
    return () => controller.abort();
  }, [base, memberId, revision]);
  const data = state.data;
  const stale = data && (data.occupancyStatus !== target.occupancy_status || String(target.occupancy_version) !== data.occupancyVersion);
  const candidate = stale ? null : selectedRosterCandidate(data, selected);
  return <Modal open title="입주자 명부 확인" description={`${target.building_no ?? ""} / ${target.unit_no ?? ""}`} onClose={onClose}
    footer={<Button variant="secondary" onClick={onClose}>닫기</Button>}>
    <div className="grid max-h-[60vh] gap-4 overflow-y-auto pr-1">
      <Alert>명부 확인은 입주 확인 또는 본인인증을 의미하지 않습니다. 현재는 조회 및 선택 미리보기만 지원하며, 개인정보 저장이나 활성화 코드 발급은 수행하지 않습니다.</Alert>
      {state.loading && <p role="status" className="text-sm text-fixops-muted">입주자 명부 조회 중…</p>}
      {state.error && <><Alert tone="error">{state.error}</Alert><Button variant="secondary" onClick={()=>setRevision(v=>v+1)}>다시 조회</Button></>}
      {stale && <Alert tone="warning">세대 상태가 변경되었습니다. 창을 닫고 세대 목록을 다시 조회해 주세요.</Alert>}
      {data && !stale && <>
        {data.matchType === "NONE" ? <Alert>일치하는 활성 입주자 명부가 없습니다. 명부 없이도 기존 방식으로 활성화 코드를 발급할 수 있습니다. 직접 입력은 후속 단계에서 지원합니다.</Alert> : <fieldset className="grid min-w-0 gap-2">
          <legend className="mb-2 text-sm font-semibold">대표 입주민 후보 ({data.candidateCount}명)</legend>
          <p className="text-xs text-fixops-muted">{data.matchType === "SINGLE" ? "한 명의 후보를 자동 선택했습니다." : "대표 입주민을 직접 선택해 주세요."}</p>
          {data.candidates.map(c=><label key={c.rosterEntryId} className={`flex cursor-pointer items-center gap-3 rounded-xl border p-3 ${selected===c.rosterEntryId ? "border-fixops-primary" : "border-fixops-border"}`}>
            <input type="radio" name={group} value={c.rosterEntryId} checked={selected===c.rosterEntryId} onChange={()=>setSelected(c.rosterEntryId)} />
            <span className="min-w-0"><span className="block break-words text-sm font-semibold">{c.name}</span><span className="block text-xs text-fixops-muted">{c.maskedContact}</span></span>
          </label>)}
        </fieldset>}
        {candidate && <section className="grid gap-3 rounded-xl border border-fixops-border p-4">
          <h3 className="text-sm font-semibold">선택 정보 미리보기 (미저장)</h3>
          <Field label="성명" value={candidate.name} readOnly />
          <Field label="연락처 (마스킹)" value={candidate.maskedContact} readOnly />
        </section>}
        <Button variant="secondary" onClick={()=>setRevision(v=>v+1)}>명부 다시 조회</Button>
      </>}
    </div>
  </Modal>;
}
