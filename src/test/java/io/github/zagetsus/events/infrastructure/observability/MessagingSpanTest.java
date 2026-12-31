package io.github.zagetsus.events.infrastructure.observability;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.junit.jupiter.api.Assertions.*;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanId;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;

class MessagingSpanTest {
    @Test
    void unsampledContextPropagatesAndDuplicateHeadersAreRejected() {
        var exporter = InMemorySpanExporter.create();
        try (var provider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                .build()) {
            var tracer = provider.get("test");
            var headers = new RecordHeaders();
            var trace = "0123456789abcdef0123456789abcdef";
            try (var attempt = MessagingSpan.publication(tracer, "00-" + trace + "-0123456789abcdef-00")) {
                MessagingSpan.inject(headers);
            }
            try (var delivery = MessagingSpan.notification(tracer, headers)) {
                assertEquals(trace, MDC.get("traceId"));
                assertFalse(Span.current().getSpanContext().isSampled());
            }
            assertTrue(exporter.getFinishedSpanItems().isEmpty());
            headers.add("traceparent", headers.lastHeader("traceparent").value());
            try (var delivery = MessagingSpan.notification(tracer, headers)) {
                assertNotEquals(trace, MDC.get("traceId"));
            }
            assertEquals(1, exporter.getFinishedSpanItems().size());
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(
            strings = {
                "broken",
                "00-00000000000000000000000000000000-0123456789abcdef-01",
                "00-0123456789abcdef0123456789abcdef-0000000000000000-01"
            })
    void invalidOrAbsentParentsStartIndependentTracesAndRestoreWorkerContext(String parent) {
        var exporter = InMemorySpanExporter.create();
        try (var provider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(exporter))
                .build()) {
            var tracer = provider.get("test");
            var original = MDC.get("traceId");
            var headers = new RecordHeaders();
            if (parent != null) {
                headers.add("traceparent", parent.getBytes(US_ASCII));
            }
            try (var worker = MessagingSpan.publication(tracer, null)) {
                var workerContext = Span.current().getSpanContext();
                try (var attempt = MessagingSpan.publication(tracer, parent)) {
                    assertNotEquals(workerContext.getTraceId(), MDC.get("traceId"));
                    assertEquals(Span.current().getSpanContext().getSpanId(), MDC.get("spanId"));
                }
                try (var consumer = MessagingSpan.notification(tracer, headers)) {
                    assertNotEquals(workerContext.getTraceId(), MDC.get("traceId"));
                    consumer.failed();
                }
                assertEquals(workerContext, Span.current().getSpanContext());
                assertEquals(workerContext.getTraceId(), MDC.get("traceId"));
                assertEquals(workerContext.getSpanId(), MDC.get("spanId"));
            }
            assertEquals(original, MDC.get("traceId"));
            var spans = exporter.getFinishedSpanItems();
            assertEquals(
                    3, spans.stream().map(span -> span.getTraceId()).distinct().count());
            assertTrue(spans.stream().allMatch(span -> span.getParentSpanId().equals(SpanId.getInvalid())));
        }
    }
}
