package com.linyi.pighealth.ai.controller;

import com.linyi.pighealth.ai.dto.ConversationRequests;

import com.linyi.pighealth.ai.service.BusinessFacts;
import com.linyi.pighealth.ai.service.ConversationService;

import com.linyi.pighealth.system.exception.ApiError;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

@RestController
@RequestMapping("/api/v1/farms/{farm}")
public class ConversationController {
    private final ConversationService service;

    private final BusinessFacts facts;

    public ConversationController(ConversationService service, BusinessFacts facts) {
        this.facts = facts;
        this.service = service;
    }

    @GetMapping("/conversation-houses")
    public Object houses(@PathVariable UUID farm) {
        return facts.houses(farm);
    }

    @GetMapping("/conversations")
    public Object list(@PathVariable UUID farm) {
        return service.list(farm);
    }

    @PostMapping("/conversations")
    public UUID create(@PathVariable UUID farm, @RequestBody ConversationRequests.Create input) {
        return service.create(farm, input);
    }

    @GetMapping("/conversations/{id}/messages")
    Object messages(@PathVariable UUID farm, @PathVariable UUID id,
                    @RequestParam(required = false) Integer beforeSequence,
                    @RequestParam(required = false) Integer limit) {
        return service.messages(farm, id, beforeSequence, limit);
    }

    @PostMapping("/conversations/{id}/answers")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Object ask(
            @PathVariable UUID farm, @PathVariable UUID id, @RequestBody ConversationRequests.Ask input) {
        return service.ask(farm, id, input);
    }

    @GetMapping("/answer-runs/{id}")
    public Object run(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.run(farm, id);
    }

    @PostMapping("/answer-runs/{id}/feedback")
    public UUID feedback(@PathVariable UUID farm, @PathVariable UUID id,
            @RequestBody ConversationRequests.Feedback input) {
        return service.feedback(farm, id, input);
    }

    @PostMapping("/answer-runs/{id}/cancel")
    public UUID cancel(@PathVariable UUID farm, @PathVariable UUID id) {
        return service.cancel(farm, id);
    }

    @GetMapping("/messages/{id}/citations/{key}")
    public Object citation(@PathVariable UUID farm, @PathVariable UUID id, @PathVariable String key) {
        return service.citation(farm, id, key);
    }

    @GetMapping(value = "/answer-runs/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(
            @PathVariable UUID farm,
            @PathVariable UUID id,
            @RequestHeader(value = "Last-Event-ID", defaultValue = "0") int last) {
        ApiError.require(last >= 0 && last < 1000, 422, "INVALID_EVENT_ID");
        var stream = service.stream(farm, id);
        var emitter = new SseEmitter(90000L);
        var closed = new AtomicBoolean();
        emitter.onCompletion(() -> closed.set(true));
        emitter.onTimeout(() -> closed.set(true));
        Thread.startVirtualThread(() -> pump(stream, emitter, last, closed));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    private void pump(
            ConversationService.Stream stream, SseEmitter emitter, int last, AtomicBoolean closed) {
        try {
            int n = 0;
            Map<String, Object> snapshot;
            String status, lastStage = "";
            do {
                if (closed.get()) return;
                snapshot = service.snapshot(stream);
                status = (String) snapshot.get("status");
                if (Boolean.TRUE.equals(snapshot.get("hidden")))
                    throw new ApiError(403, "ACCESS_CHANGED");
                if (!status.equals("QUEUED") && n == 0 && ++n > last)
                    send(emitter, n, "started", Map.of("status", "RUNNING"));
                if (!Set.of("QUEUED", "RUNNING").contains(status)) break;
                String stage = Objects.toString(snapshot.get("stage"), "");
                if (!stage.isEmpty() && !stage.equals(lastStage)) {
                    // Transient progress never takes a durable result sequence number.
                    emitter.send(SseEmitter.event().name("stage").data(Map.of("text", stage)));
                    lastStage = stage;
                }
                Thread.sleep(650);
            } while (true);
            String keys = (String) snapshot.get("citationKeys");
            var citations = keys.isEmpty() ? List.<String>of() : List.of(keys.split(","));
            for (String key : citations) {
                if (++n <= last) continue;
                ensureVisible(stream);
                send(emitter, n, "evidence", Map.of("key", key));
            }
            String body = (String) snapshot.get("body");
            if (body != null) {
                for (int i = 0; i < body.length(); ) {
                    int end = Math.min(i + 256, body.length());
                    if (end < body.length() && Character.isHighSurrogate(body.charAt(end - 1)))
                        end--;
                    if (++n > last) {
                        ensureVisible(stream);
                        send(emitter, n, "delta", Map.of("text", body.substring(i, end)));
                    }
                    i = end;
                }
            }
            if (++n > last) {
                ensureVisible(stream);
                send(
                        emitter,
                        n,
                        status.toLowerCase(Locale.ROOT),
                        Map.of(
                                "status",
                                status,
                                "citationKeys",
                                citations,
                                "errorCode",
                                Objects.toString(snapshot.get("errorCode"), "")));
            }
            emitter.complete();
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            emitter.complete();
        }
    }

    private void ensureVisible(ConversationService.Stream stream) {
        ApiError.require(
                !Boolean.TRUE.equals(service.snapshot(stream).get("hidden")),
                403,
                "ACCESS_CHANGED");
    }

    private void send(SseEmitter emitter, int id, String event, Object data)
            throws java.io.IOException {
        emitter.send(SseEmitter.event().id(Integer.toString(id)).name(event).data(data));
    }
}
