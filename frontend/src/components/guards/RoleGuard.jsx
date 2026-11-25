import { Link, Outlet } from "react-router-dom";
import { useOrganization } from "../../features/member/OrganizationProvider";
import { Alert, Card } from "../ui";
export default function RoleGuard({ roles }) {
  const { activeOrganizationId, activeRole } = useOrganization();
  if (activeOrganizationId == null) return <Card className="grid gap-4 p-7"><Alert>업무 조직을 먼저 선택해 주세요. 소속 조직이 없다면 가입을 신청할 수 있습니다.</Alert><Link className="text-fixops-primary underline" to="/organizations/join">조직 가입·초대 수락</Link></Card>;
  if (!roles.includes(activeRole)) return <Card className="grid gap-4 p-7"><Alert tone="error">선택한 조직에서는 해당 기능을 이용할 권한이 없습니다.</Alert><Link className="text-fixops-primary underline" to="/member">대시보드로 돌아가기</Link></Card>;
  return <Outlet key={String(activeOrganizationId)} />;
}
