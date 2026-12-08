package com.fixops.workorder.common.security.dto;

import com.fixops.workorder.common.security.domain.MemberRole;

// Member에서 반환하는 실제 응답 필드
public record AuthorizationDecision(Long memberId, Long membershipId,
                                    Long organizationId,
                                    MemberRole role,
                                    Boolean allowed, String accountType, Long occupancyVersion) {
    public AuthorizationDecision(Long memberId, Long membershipId, Long organizationId, MemberRole role, Boolean allowed) {
        this(memberId,membershipId,organizationId,role,allowed,"PERSONAL",null);
    }
    public boolean validOccupancy() {
        if ("HOUSEHOLD".equals(accountType)) return role == MemberRole.USER && occupancyVersion != null && occupancyVersion > 0;
        return (accountType == null || "PERSONAL".equals(accountType)) && occupancyVersion == null;
    }
    public boolean ownsOccupancy(Long storedVersion) {
        return validOccupancy() && java.util.Objects.equals(occupancyVersion, storedVersion);
    }
}