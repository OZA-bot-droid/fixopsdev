package com.fixops.workorder.workorder.controller;

import com.fixops.workorder.common.response.BusinessException;
import com.fixops.workorder.common.security.client.MemberAuthorizationClient;
import com.fixops.workorder.workorder.repository.WorkOrderRepository;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InventoryWorkOrderCheckControllerTest {
    @Test void wrongServiceCredentialNeverQueriesMemberOrOrders() {
        var orders = mock(WorkOrderRepository.class);
        var member = mock(MemberAuthorizationClient.class);
        var controller = new InventoryWorkOrderCheckController(orders, member, "x".repeat(48));
        assertThrows(BusinessException.class, () -> controller.check(1L,"Bearer test","inventory","wrong",
            new InventoryWorkOrderCheckController.Scope(20L,30L)));
        assertThrows(BusinessException.class, () -> controller.check(1L,"Bearer test","mcp","x".repeat(48),
            new InventoryWorkOrderCheckController.Scope(20L,30L)));
        verifyNoInteractions(orders,member);
    }
}
