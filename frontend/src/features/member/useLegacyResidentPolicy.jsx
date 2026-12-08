import { useEffect, useState } from "react";
import { authHttp } from "../../api/authSession";
import { getResidentVerificationMethods } from "./residentApi";
import { explainError } from "../../api/errors";
import { Alert, Button } from "../../components/ui";
import { legacyMutationAllowed } from "./legacyResidentPolicy.mjs";

export function useLegacyResidentPolicy(scopeKey, { publicAccess = false } = {}) {
  const [revision, setRevision] = useState(0);
  const [result, setResult] = useState(null);
  const key = JSON.stringify([scopeKey, revision, publicAccess]);
  useEffect(() => {
    if (!scopeKey) return;
    const controller = new AbortController();
    const request = publicAccess ? authHttp.get("/resident-enrollments/verification-methods", { signal: controller.signal }).then(r => r.data?.data) : getResidentVerificationMethods(controller.signal);
    request.then(data => {
      if (typeof data?.legacyEnrollmentEnabled !== "boolean") throw new Error("INVALID_RESPONSE");
      if (!controller.signal.aborted) setResult({ key, data, error: "" });
    }).catch(e => {
      if (!controller.signal.aborted) setResult({ key, data: null, error: explainError(e) });
    });
    return () => controller.abort();
  }, [key, scopeKey, publicAccess]);
  const current = result?.key === key ? result : null;
  return {
    allowed: legacyMutationAllowed(current?.data),
    loading: !current,
    error: current?.error ?? "",
    retry: () => setRevision(v => v + 1),
  };
}
export function LegacyResidentPolicyNotice({ policy }) {
  if (policy.allowed) return null;
  if (policy.loading) return <p role="status">등록 정책 확인 중… 신규 발급 및 승인은 제한됩니다.</p>;
  if (policy.error) return <div className="grid gap-2"><Alert tone="error">등록 정책을 확인할 수 없습니다. 신규 발급 및 승인은 제한됩니다. {policy.error}</Alert><Button variant="secondary" onClick={policy.retry}>정책 다시 확인</Button></div>;
  return <Alert>기존 개인 입주민 신규 등록이 종료되었습니다. 신규 세대 계정은 세대 계정 관리에서 발급하세요. 기존 내역 조회 및 정리는 계속 가능합니다.</Alert>;
}
