package com.skala.helpdesk.config;

import com.skala.helpdesk.advisor.AuditAdvisor;
import com.skala.helpdesk.advisor.ContextualQueryAdvisor;
import com.skala.helpdesk.advisor.SafetyAdvisor;
import com.skala.helpdesk.advisor.TokenMeterAdvisor;
import com.skala.helpdesk.audit.AuditLog;
import com.skala.helpdesk.memory.MaskingChatMemoryRepository;
import com.skala.helpdesk.memory.PersonalDataMasker;
import com.skala.helpdesk.rag.IngestService;
import com.skala.helpdesk.tools.OrderQueryTools;
import com.skala.helpdesk.tools.OrderTools;
import com.skala.helpdesk.tools.ReturnPolicyTools;
import com.skala.helpdesk.tools.TicketTools;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.ai.vectorstore.VectorStore;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration
public class AiConfig {

    static final int MEMORY_ADVISOR_ORDER = 200;
    static final int CONTEXTUAL_QUERY_ADVISOR_ORDER = 250;
    static final int RAG_ADVISOR_ORDER = 300;

    @Bean
    ChatMemory chatMemory(
            ChatMemoryRepository repository,
            PersonalDataMasker masker,
            HelpDeskProperties properties) {
        // 저장 경계에서만 가린다 — 모델과 도구에는 원문이 그대로 간다.
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(new MaskingChatMemoryRepository(repository, masker))
                .maxMessages(properties.memory().maxMessages())
                .build();
    }

    @Bean
    ChatClient helpDeskClient(
            ChatClient.Builder builder,
            VectorStore vectorStore,
            ChatMemory chatMemory,
            HelpDeskProperties properties,
            OrderTools orderTools,
            OrderQueryTools orderQueryTools,
            ReturnPolicyTools returnPolicyTools,
            TicketTools ticketTools,
            AuditLog auditLog,
            MeterRegistry meterRegistry,
            @Value("classpath:prompts/system.st") Resource systemPrompt) {

        // 권한은 프롬프트가 아니라 필터로 강제한다.
        // 내부 전용 문서(상담원 응대 매뉴얼 등)는 고객 대화의 검색 범위에 아예 들어오지 않는다.
        SearchRequest searchRequest = SearchRequest.builder()
                .topK(properties.rag().topK())
                .similarityThreshold(properties.rag().threshold())
                .filterExpression(new FilterExpressionBuilder()
                        .eq("audience", IngestService.AUDIENCE_PUBLIC)
                        .build())
                .build();

        return builder
                .defaultSystem(systemPrompt)
                .defaultAdvisors(
                        new AuditAdvisor(auditLog),
                        new SafetyAdvisor(),
                        MessageChatMemoryAdvisor.builder(chatMemory)
                                .order(MEMORY_ADVISOR_ORDER)
                                .build(),
                        new ContextualQueryAdvisor(CONTEXTUAL_QUERY_ADVISOR_ORDER),
                        QuestionAnswerAdvisor.builder(vectorStore)
                                .searchRequest(searchRequest)
                                .order(RAG_ADVISOR_ORDER)
                                .build(),
                        new TokenMeterAdvisor(meterRegistry))
                .defaultTools(orderTools, orderQueryTools, returnPolicyTools, ticketTools)
                .build();
    }
}
