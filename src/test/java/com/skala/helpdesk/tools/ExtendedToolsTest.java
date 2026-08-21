package com.skala.helpdesk.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.config.HelpDeskProperties;
import com.skala.helpdesk.policy.ReturnEligibilityService;
import com.skala.helpdesk.repository.MemberRepository;
import com.skala.helpdesk.repository.OrderRepository;
import com.skala.helpdesk.repository.ProductRepository;
import com.skala.helpdesk.repository.ShipmentEventRepository;
import com.skala.helpdesk.repository.entity.Member;
import com.skala.helpdesk.repository.entity.Order;
import com.skala.helpdesk.repository.entity.Product;
import com.skala.helpdesk.ticket.TicketService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

/** 확장된 도구들의 권한 격리와 판정 로직. */
class ExtendedToolsTest {

    private OrderRepository orders;
    private ProductRepository products;
    private MemberRepository members;
    private ShipmentEventRepository shipments;
    private TicketService ticketService;
    private ReturnPolicyTools policyTools;
    private OrderQueryTools queryTools;
    private TicketTools ticketTools;

    @BeforeEach
    void setUp() {
        orders = mock(OrderRepository.class);
        products = mock(ProductRepository.class);
        members = mock(MemberRepository.class);
        shipments = mock(ShipmentEventRepository.class);
        ticketService = mock(TicketService.class);

        HelpDeskProperties properties = new HelpDeskProperties(
                new HelpDeskProperties.Rag(5, 0.35),
                new HelpDeskProperties.Memory(20, 30),
                new HelpDeskProperties.Tool(5),
                new HelpDeskProperties.Input(4000),
                new HelpDeskProperties.Cache(true, 0.92, 200));
        ToolCallTracker tracker = new ToolCallTracker();
        tracker.begin("test-trace");
        AuditLog auditLog = new AuditLog();
        ToolMetrics metrics = new ToolMetrics(new SimpleMeterRegistry());

        ReturnEligibilityService eligibility = new ReturnEligibilityService(products);
        policyTools = new ReturnPolicyTools(
                orders, products, members, eligibility, tracker, properties, auditLog, metrics);
        queryTools = new OrderQueryTools(
                orders, shipments, tracker, properties, auditLog, metrics);
        ticketTools = new TicketTools(
                orders, ticketService, eligibility, tracker, properties, auditLog, metrics);
    }

    @Test
    void withinSevenDaysIsReturnable() {
        deliveredOrder("12300", "user1", "EP-200", LocalDate.now().minusDays(2));
        returnableProduct("EP-200");

        assertThat(policyTools.checkReturnEligibility("12300", contextOf("user1")))
                .contains("판정=반품가능")
                .contains("경과 2일");
    }

    @Test
    void afterSevenDaysIsNotReturnable() {
        deliveredOrder("12100", "user1", "LT-400", LocalDate.now().minusDays(19));
        returnableProduct("LT-400");

        assertThat(policyTools.checkReturnEligibility("12100", contextOf("user1")))
                .contains("판정=반품불가");
    }

    @Test
    void blockedProductIsNotReturnableRegardlessOfElapsedDays() {
        deliveredOrder("12200", "user1", "HY-300", LocalDate.now().minusDays(1));
        when(products.findById("HY-300")).thenReturn(Optional.of(
                new Product("HY-300", "칫솔 살균기", "위생용품", false, 0, "위생용품은 반품이 제한됩니다.")));

        assertThat(policyTools.checkReturnEligibility("12200", contextOf("user1")))
                .contains("판정=반품불가")
                .contains("위생용품");
    }

    @Test
    void undeliveredOrderCannotBeJudged() {
        when(orders.findByIdAndOwnerId("12345", "user1")).thenReturn(Optional.of(
                new Order("12345", "user1", "무선 키보드", "배송중", "2026-08-22", "KB-100", null, 89000)));
        returnableProduct("KB-100");

        assertThat(policyTools.checkReturnEligibility("12345", contextOf("user1")))
                .contains("판정=판정불가");
    }

    @Test
    void goldMemberWithRemainingExemptionPaysNothing() {
        deliveredOrder("12300", "user1", "EP-200", LocalDate.now().minusDays(2));
        returnableProduct("EP-200");
        when(members.findByUserId("user1")).thenReturn(Optional.of(
                new Member("user1", "GOLD", 1, 2026)));

        assertThat(policyTools.estimateReturnFee("12300", contextOf("user1")))
                .contains("반품비=0원")
                .contains("면제적용=예");
    }

    @Test
    void basicMemberPaysTheFullFee() {
        deliveredOrder("12300", "user2", "EP-200", LocalDate.now().minusDays(2));
        returnableProduct("EP-200");
        when(members.findByUserId("user2")).thenReturn(Optional.of(
                new Member("user2", "BASIC", 0, 2026)));

        assertThat(policyTools.estimateReturnFee("12300", contextOf("user2")))
                .contains("반품비=3000원")
                .contains("면제적용=아니오");
    }

    @Test
    void everyNewToolRefusesAnotherUsersOrder() {
        when(orders.findByIdAndOwnerId("99999", "user1")).thenReturn(Optional.empty());
        ToolContext asUser1 = contextOf("user1");

        assertThat(policyTools.checkReturnEligibility("99999", asUser1))
                .isEqualTo("해당 주문을 찾을 수 없습니다.");
        assertThat(policyTools.estimateReturnFee("99999", asUser1))
                .isEqualTo("해당 주문을 찾을 수 없습니다.");
        assertThat(queryTools.trackShipment("99999", asUser1))
                .isEqualTo("해당 주문을 찾을 수 없습니다.");
        verify(shipments, never()).findByOrderIdOrderByOccurredAtAsc(any());
    }

    @Test
    void listMyOrdersOnlyQueriesTheCallersOwnOrders() {
        when(orders.findByOwnerIdOrderByIdDesc("user1")).thenReturn(List.of(
                new Order("12345", "user1", "무선 키보드", "배송중", "2026-08-22",
                        "KB-100", null, 89000)));

        assertThat(queryTools.listMyOrders(contextOf("user1"))).contains("무선 키보드");
        verify(orders).findByOwnerIdOrderByIdDesc("user1");
        verify(orders, never()).findByOwnerIdOrderByIdDesc("user2");
    }

    @Test
    void membershipIsAlwaysReadFromTheToolContextUser() {
        when(members.findByUserId("user1")).thenReturn(Optional.of(
                new Member("user1", "GOLD", 1, 2026)));

        assertThat(policyTools.myMembership(contextOf("user1")))
                .contains("등급 GOLD")
                .contains("잔여 1회");
        verify(members).findByUserId("user1");
    }

    @Test
    void createTicketRefusesBlockedProductWithoutCallingTicketService() {
        deliveredOrder("12200", "user1", "HY-300", LocalDate.now().minusDays(1));
        when(products.findById("HY-300")).thenReturn(Optional.of(
                new Product("HY-300", "칫솔 살균기", "위생용품", false, 0, "위생용품은 반품이 제한됩니다.")));

        assertThat(ticketTools.createTicket("12200", "REFUND", "단순 변심", contextOf("user1")))
                .contains("판정=반품불가")
                .contains("접수할 수 없습니다");
        verify(ticketService, never()).request(any(), any(), any(), any());
    }

    @Test
    void createTicketRefusesExpiredOrder() {
        deliveredOrder("12100", "user1", "LT-400", LocalDate.now().minusDays(19));
        returnableProduct("LT-400");

        assertThat(ticketTools.createTicket("12100", "REFUND", "단순 변심", contextOf("user1")))
                .contains("판정=반품불가");
        verify(ticketService, never()).request(any(), any(), any(), any());
    }

    @Test
    void cancellingAnotherUsersTicketIsIndistinguishableFromMissing() {
        when(ticketService.cancel("TCK-0001", "user1"))
                .thenReturn(TicketService.CancelResult.NOT_FOUND);

        assertThat(ticketTools.cancelTicket("TCK-0001", contextOf("user1")))
                .isEqualTo("해당 티켓을 찾을 수 없습니다.");
    }

    @Test
    void approvedTicketCannotBeCancelled() {
        when(ticketService.cancel("TCK-0002", "user1"))
                .thenReturn(TicketService.CancelResult.NOT_CANCELLABLE);

        assertThat(ticketTools.cancelTicket("TCK-0002", contextOf("user1")))
                .contains("이미 처리되어 취소할 수 없습니다");
    }

    private void deliveredOrder(String id, String owner, String productCode, LocalDate deliveredAt) {
        when(orders.findByIdAndOwnerId(id, owner)).thenReturn(Optional.of(
                new Order(id, owner, "테스트 상품", "배송완료", deliveredAt.toString(),
                        productCode, deliveredAt, 32000)));
    }

    private void returnableProduct(String code) {
        when(products.findById(code)).thenReturn(Optional.of(
                new Product(code, "테스트 상품", "주변기기", true, 3000, null)));
    }

    private ToolContext contextOf(String userId) {
        return new ToolContext(Map.of("userId", userId, "traceId", "test-trace"));
    }
}
