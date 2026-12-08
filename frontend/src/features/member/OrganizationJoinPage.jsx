import { useRef, useState } from "react";
import { useAuth } from "./AuthProvider";
import { acceptInvitation } from "./organizationApi";
import { explainError } from "../../api/errors";
import { Alert, Button, Card, Field } from "../../components/ui";
import { PageHeader } from "../../components/layout/AppLayout";
import LinkButton from "../../components/ui/LinkButton";

export default function OrganizationJoinPage() {
  const { clearAuth } = useAuth();
  const [token, setToken] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const pending = useRef(false);
  return <>
    <PageHeader title="기존 조직 이용하기" description="조직 관리자에게 받은 초대 코드로 소속을 연결하세요." action={<LinkButton to="/member/applications">내 신청 내역</LinkButton>} />
    <Card className="grid max-w-xl gap-4 p-6">
      <h2 className="font-bold">직원·기술자 초대 수락</h2>
      <p className="text-sm text-fixops-muted">초대받은 이메일로 로그인해야 합니다. 수락 후 소속 조직과 역할이 자동 지정되며 다시 로그인합니다.</p>
      <form className="grid gap-3" onSubmit={async (e) => {
        e.preventDefault();
        if (pending.current || !token.trim()) return;
        pending.current = true;
        setBusy(true);
        setError("");
        try {
          await acceptInvitation(token.trim());
          setToken("");
          clearAuth("초대 수락이 완료되었습니다. 새 권한을 적용하려면 다시 로그인해 주세요.");
        } catch (e) { setError(explainError(e)); }
        finally { pending.current = false; setBusy(false); }
      }}>
        <Field label="초대 코드" type="password" autoComplete="off" required maxLength={128} value={token} onChange={e => setToken(e.target.value)} />
        {error && <Alert tone="error">{error}</Alert>}
        <Button type="submit" disabled={busy || !token.trim()}>초대 수락</Button>
      </form>
      <p className="text-xs text-fixops-muted">입주민은 주민 등록 화면에서 기존 등록 절차를 이용하세요. 세대 계정 활성화는 후속 단계에서 제공됩니다.</p>
      <LinkButton to="/residents/enroll">입주민 등록</LinkButton>
    </Card>
  </>;
}
