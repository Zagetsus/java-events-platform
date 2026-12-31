package io.github.zagetsus.events.infrastructure.observability;

import static java.nio.charset.StandardCharsets.US_ASCII;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import java.util.List;
import org.apache.kafka.common.header.Headers;
import org.slf4j.MDC;

/** One synchronous attempt. Never inherit the poller's or listener thread's ambient parent. */
public final class MessagingSpan implements AutoCloseable {
    private static final String HEADER = "traceparent";
    private static final W3CTraceContextPropagator W3C = W3CTraceContextPropagator.getInstance();
    private static final TextMapGetter<String> PARENT_ONLY = new TextMapGetter<>() {
        @Override
        public Iterable<String> keys(String carrier) {
            return List.of(HEADER);
        }

        @Override
        public String get(String carrier, String key) {
            return HEADER.equals(key) ? carrier : null;
        }
    };

    private final Span span;
    private final Scope scope;
    private final String previousTrace = MDC.get("traceId");
    private final String previousSpan = MDC.get("spanId");

    private MessagingSpan(Tracer tracer, String name, SpanKind kind, String parent) {
        var context = Context.root();
        if (parent != null && parent.length() == 55) {
            context = W3C.extract(context, parent, PARENT_ONLY);
        }
        span = tracer.spanBuilder(name).setSpanKind(kind).setParent(context).startSpan();
        scope = context.with(span).makeCurrent();
        MDC.put("traceId", span.getSpanContext().getTraceId());
        MDC.put("spanId", span.getSpanContext().getSpanId());
    }

    public static MessagingSpan publication(Tracer tracer, String parent) {
        return new MessagingSpan(tracer, "outbox.publish", SpanKind.PRODUCER, parent);
    }

    public static MessagingSpan notification(Tracer tracer, Headers headers) {
        var values = headers.headers(HEADER).iterator();
        byte[] value = values.hasNext() ? values.next().value() : null;
        String parent = value != null && value.length == 55 && !values.hasNext() ? new String(value, US_ASCII) : null;
        return new MessagingSpan(tracer, "notifications.process", SpanKind.CONSUMER, parent);
    }

    public static String currentParent() {
        var result = new StringBuilder();
        W3C.inject(Context.current(), result, (carrier, key, value) -> {
            if (HEADER.equals(key)) {
                carrier.append(value);
            }
        });
        return result.isEmpty() ? null : result.toString();
    }

    public static void inject(Headers headers) {
        String parent = currentParent();
        if (parent != null) {
            headers.add(HEADER, parent.getBytes(US_ASCII));
        }
    }

    public void failed() {
        span.setStatus(StatusCode.ERROR);
    }

    @Override
    public void close() {
        scope.close();
        restore("traceId", previousTrace);
        restore("spanId", previousSpan);
        span.end();
    }

    private static void restore(String key, String value) {
        if (value == null) {
            MDC.remove(key);
        } else {
            MDC.put(key, value);
        }
    }
}
