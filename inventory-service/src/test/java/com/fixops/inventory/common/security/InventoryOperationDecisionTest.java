package com.fixops.inventory.common.security;

import com.fixops.inventory.common.exception.auth.OrgAccessDeniedException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static com.fixops.inventory.common.security.InventoryAuthorization.Operation.*;

class InventoryOperationDecisionTest {
    private InventoryAuthorization.OperationDecision decision(String kind, String role, String adminKind,
            Long complex, String operation) {
        return new InventoryAuthorization.OperationDecision(5L, 6L, 20L, complex,
            kind, role, true, "PERSONAL", adminKind, operation);
    }

    @Test void buildingAdminAcceptsValidatedContext() {
        var d = decision("BUILDING", "ADMIN", "DELEGATED", 30L, "PART_WRITE");
        assertEquals(20L, InventoryAuthorization.validateOperation(d, 20L, 30L, PART_WRITE).organizationId());
        assertThrows(OrgAccessDeniedException.class, () -> InventoryAuthorization.validateOperation(d, 20L, 31L, PART_WRITE));
        assertThrows(OrgAccessDeniedException.class, () -> InventoryAuthorization.validateOperation(d, 21L, 30L, PART_WRITE));
    }

    @Test void technicianCanDeactivateButCannotWrite() {
        var d = decision("BUILDING", "TECHNICIAN", null, 30L, "PART_DEACTIVATE");
        assertFalse(InventoryAuthorization.validateOperation(d, 20L, 30L, PART_DEACTIVATE).isAdmin());
        var write = decision("BUILDING", "TECHNICIAN", null, 30L, "PART_WRITE");
        assertThrows(OrgAccessDeniedException.class, () -> InventoryAuthorization.validateOperation(write, 20L, 30L, PART_WRITE));
        assertThrows(OrgAccessDeniedException.class, () -> InventoryAuthorization.validateOperation(d, 20L, 30L, PART_READ));
    }

    @Test void factoryRejectsComplexAndBuildingTechnicianRequiresOne() {
        var admin = decision("FACTORY", "ADMIN", "OWNER", 30L, "PART_READ");
        var technician = decision("BUILDING", "TECHNICIAN", null, null, "PART_READ");
        assertThrows(OrgAccessDeniedException.class, () -> InventoryAuthorization.validateOperation(admin, 20L, 30L, PART_READ));
        assertThrows(OrgAccessDeniedException.class, () -> InventoryAuthorization.validateOperation(technician, 20L, null, PART_READ));
    }
}
