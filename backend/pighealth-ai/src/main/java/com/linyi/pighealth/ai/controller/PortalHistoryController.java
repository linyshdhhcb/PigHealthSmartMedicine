package com.linyi.pighealth.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.dto.PortalConversationRequests.Rename;
import com.linyi.pighealth.ai.dto.PortalConversationRequests.Send;
import com.linyi.pighealth.ai.service.PortalHistory;
import com.linyi.pighealth.ai.vo.PortalConversationResponses.*;
import com.linyi.pighealth.system.exception.ApiError;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me/portal-conversations")
public class PortalHistoryController {
    private final PortalHistory history;
    private final ObjectMapper json;

    public PortalHistoryController(PortalHistory history, ObjectMapper json) {
        this.history = history;
        this.json = json;
    }

    @GetMapping
    public ResponseEntity<List<Summary>> list(@RequestParam(defaultValue = "0") int offset) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.list(offset));
    }

    @GetMapping("/{id}")
    public ResponseEntity<Detail> read(@PathVariable UUID id, @RequestParam(required = false) Integer before) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.read(id, before));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<Summary> rename(@PathVariable UUID id, @RequestBody Rename input) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(history.rename(id, input));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @RequestParam long version) {
        history.delete(id, version);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/streams/{requestId}")
    public ResponseEntity<Void> cancel(@PathVariable UUID requestId) {
        history.cancel(requestId);
        return ResponseEntity.noContent().build();
    }

    // Flush on the request thread so each authorization check sees the original authenticated request.
    @PostMapping("/stream")
    public void stream(@RequestBody Send input, HttpServletResponse response) {
        try {
            var result = history.stream(input, stage -> send(response, "stage", new Text(stage)),
                    delta -> send(response, "delta", new Text(delta)));
            send(response, "completed", result);
        } catch (UncheckedIOException disconnected) {
            // The peer has gone away. The service never commits a draft.
        } catch (RuntimeException failure) {
            if (!response.isCommitted()) throw failure;
            String code = failure instanceof ApiError ? failure.getMessage() : "STREAM_FAILED";
            try {
                send(response, "failed", new Failure(code));
            } catch (UncheckedIOException disconnected) {
                // Nothing else can be written to this stream.
            }
        }
    }

    private void send(HttpServletResponse response, String event, Object data) {
        try {
            if (!response.isCommitted()) {
                response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.setHeader("X-Accel-Buffering", "no");
                response.setHeader("Cache-Control", "no-store, no-transform");
            }
            String frame = "event: " + event + "\ndata: " + json.writeValueAsString(data) + "\n\n";
            response.getOutputStream().write(frame.getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
