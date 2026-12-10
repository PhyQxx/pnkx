package com.pnkx.ai.structured;

import com.pnkx.ai.security.AiExecutionPrincipal;
import reactor.core.publisher.Mono;

/**
 * Typed structured generation over the locked SDK. Business validation stays in the domain
 * layer: format correctness never implies business correctness, and this service never
 * registers business write tools.
 */
public interface StructuredAiService {

    <T> Mono<T> generate(StructuredRequest request, AiExecutionPrincipal principal);
}
