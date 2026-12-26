package com.linyi.pighealth.ai.service;

import static com.linyi.pighealth.system.exception.ApiError.field;
import static com.linyi.pighealth.system.exception.ApiError.require;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.dto.PortalConversationRequests.Rename;
import com.linyi.pighealth.ai.dto.PortalConversationRequests.Send;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper.Conversation;
import com.linyi.pighealth.ai.mapper.PortalHistoryMapper.StoredTurn;
import com.linyi.pighealth.ai.vo.PortalAnswer;
import com.linyi.pighealth.ai.vo.PortalConversationResponses.*;
import com.linyi.pighealth.knowledge.service.PublicCatalog;
import com.linyi.pighealth.knowledge.service.PublicKnowledgeRetrieval;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Personal portal transcripts are independent of farm membership and administrative roles. */
@Service
public class PortalHistory {
    private final PortalHistoryMapper mapper;
    private final Access access;
    private final PublicKnowledgeAnswers answers;
    private final PublicKnowledgeRetrieval retrieval;
    private final PublicCatalog catalog;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Map<RequestKey, Pending> running = new ConcurrentHashMap<>();

    public PortalHistory(PortalHistoryMapper mapper, Access access, PublicKnowledgeAnswers answers,
                         PublicKnowledgeRetrieval retrieval, PublicCatalog catalog, ObjectMapper json,
                         TransactionTemplate tx) {
        this.mapper = mapper;
        this.access = access;
        this.answers = answers;
        this.retrieval = retrieval;
        this.catalog = catalog;
        this.json = json;
        this.tx = tx;
    }

    private record Snapshot(UUID previousId, long previousVersion, PortalAnswer answer, List<PortalSources.Stamp> sources) {}
    private record RequestKey(UUID owner, UUID requestId) {}
    private record Pending(UUID session, AtomicBoolean stopped) {
        void check() { require(!stopped.get(), 409, "CANCELLED"); }
    }
    private record Start(Access.User user, List<PortalSources> recent, Completed replay) {}

    @Transactional
    public List<Summary> list(int offset) {
        var owner = access.current().id();
        require(offset >= 0, 422, "DOMAIN_VALIDATION");
        return mapper.list(owner, offset).stream().map(PortalHistory::summary).toList();
    }

    @Transactional
    public Detail read(UUID id, Integer before) {
        var owner = access.current().id();
        require(before == null || before > 0, 422, "DOMAIN_VALIDATION");
        var conversation = find(owner, id);
        var reader = new Reader();
        var turns = mapper.turns(owner, id, before, 30).reversed().stream().map(reader::turn).toList();
        require(find(owner, id).version() == conversation.version(), 409, "VERSION_CONFLICT");
        return new Detail(summary(conversation), turns);
    }

    @Transactional
    public Summary rename(UUID id, Rename input) {
        var owner = access.current().id();
        String title = field(input.title(), 80);
        require(title.codePoints().noneMatch(Character::isISOControl), 422, "DOMAIN_VALIDATION");
        verify(owner, id, input.version());
        require(mapper.rename(owner, id, input.version(), title) == 1, 409, "VERSION_CONFLICT");
        return summary(find(owner, id));
    }

    @Transactional
    public void delete(UUID id, long version) {
        var owner = access.current().id();
        verify(owner, id, version);
        require(mapper.remove(owner, id, version) == 1, 409, "VERSION_CONFLICT");
    }

    @Transactional
    public void cancel(UUID requestId) {
        var user = access.current();
        var pending = running.get(new RequestKey(user.id(), requestId));
        if (pending != null && user.sessionId().equals(pending.session())) pending.stopped().set(true);
    }

    /** Keep provider I/O and client writes outside transactions. No partial turns are stored. */
    public Completed stream(Send input, Consumer<String> stage, Consumer<String> delta) {
        var start = tx.execute(status -> start(input));
        if (start.replay() != null) return start.replay();
        var user = start.user();
        var key = new RequestKey(user.id(), input.requestId());
        var pending = new Pending(user.sessionId(), new AtomicBoolean());
        require(running.putIfAbsent(key, pending) == null, 409, "REQUEST_CONFLICT");
        try {
            Runnable check = () -> {
                pending.check();
                if (input.conversationId() != null)
                    verify(user.id(), input.conversationId(), input.version());
            };
            stage.accept("正在检索公开资料…");
            var round = answers.reply(user, input.question(), start.recent(), new PublicKnowledgeAnswers.Live(check, delta));
            pending.check();
            stage.accept("正在核对引用…");
            return tx.execute(status -> {
                require(user.equals(access.current()), 409, "ACCESS_CHANGED");
                pending.check();
                require(retrieval.current(round.sources().passages()), 409, "EVIDENCE_CHANGED");
                var duplicate = replay(user.id(), input);
                if (duplicate != null) return duplicate;
                UUID id = input.conversationId();
                if (id == null) id = mapper.create(user.id(), automaticTitle(input.question()));
                else verify(user.id(), id, input.version());
                String stored = encode(new Snapshot(input.conversationId(), input.version(),
                        round.answer(), round.sources().stamps()));
                require(mapper.append(user.id(), id, input.version(), input.requestId(),
                        input.question().strip(), stored) == 1, 409, "VERSION_CONFLICT");
                pending.check();
                var saved = mapper.byRequest(user.id(), input.requestId()).orElseThrow();
                return new Completed(summary(find(user.id(), id)), turn(saved, round.answer()));
            });
        } finally {
            running.remove(key, pending);
        }
    }

    private Start start(Send input) {
        var user = access.current();
        String question = field(input.question(), 500);
        require(input.requestId() != null && input.version() != null
                        && (input.conversationId() == null ? input.version() == 0 : input.version() > 0)
                        && question.indexOf('\0') < 0 && question.codePoints().anyMatch(Character::isLetterOrDigit),
                422, "DOMAIN_VALIDATION");
        var replay = replay(user.id(), input);
        if (replay != null || input.conversationId() == null) return new Start(user, List.of(), replay);
        verify(user.id(), input.conversationId(), input.version());
        var reader = new Reader();
        var recent = new ArrayList<PortalSources>();
        for (var stored : mapper.turns(user.id(), input.conversationId(), null, 4)) {
            var snapshot = decode(stored);
            if (snapshot.sources().isEmpty()) break;
            var sources = reader.restore(snapshot);
            if (sources == null) break;
            var cited = sources.citedBy(snapshot.answer());
            if (!recent.contains(cited)) recent.add(cited);
        }
        return new Start(user, recent, null);
    }

    private Completed replay(UUID owner, Send input) {
        var stored = mapper.byRequest(owner, input.requestId()).orElse(null);
        if (stored == null) return null;
        var snapshot = decode(stored);
        require(Objects.equals(snapshot.previousId(), input.conversationId())
                        && snapshot.previousVersion() == input.version()
                        && stored.question().equals(input.question().strip()), 409, "REQUEST_CONFLICT");
        return new Completed(summary(find(owner, stored.conversationId())), new Reader().turn(stored));
    }

    private static String automaticTitle(String question) {
        String clean = question.replaceAll("[\\p{Cc}\\p{Z}]+", " ").strip();
        return clean.substring(0, clean.offsetByCodePoints(0, Math.min(32, clean.codePointCount(0, clean.length()))));
    }

    private Conversation find(UUID owner, UUID id) {
        return mapper.find(owner, id, false).orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
    }

    private void verify(UUID owner, UUID id, Long version) {
        require(version != null && version > 0, 422, "DOMAIN_VALIDATION");
        require(find(owner, id).version() == version, 409, "VERSION_CONFLICT");
    }

    private static Summary summary(Conversation c) {
        return new Summary(c.id(), c.title(), c.version(), c.updatedAt(), c.turnCount());
    }

    private static Turn turn(StoredTurn stored, PortalAnswer answer) {
        return new Turn(stored.id(), stored.sequence(), stored.question(), answer, stored.createdAt());
    }

    private Snapshot decode(StoredTurn stored) {
        try {
            return json.readValue(stored.answerJson(), Snapshot.class);
        } catch (JsonProcessingException ignored) {
            throw new ApiError(500, "HISTORY_UNAVAILABLE");
        }
    }

    private String encode(Snapshot snapshot) {
        try {
            return json.writeValueAsString(snapshot);
        } catch (JsonProcessingException ignored) {
            throw new ApiError(500, "HISTORY_UNAVAILABLE");
        }
    }

    /** Deduplicate publication checks only within one read. Never reuse content across requests. */
    private final class Reader {
        private final Map<String, Optional<PublicPassage>> cache = new HashMap<>();

        Turn turn(StoredTurn stored) {
            var snapshot = decode(stored);
            return PortalHistory.turn(stored, restore(snapshot) == null ? null : snapshot.answer());
        }

        PortalSources restore(Snapshot snapshot) {
            var cards = new ArrayList<PublicCatalogEntry>();
            var passages = new ArrayList<PublicPassage>();
            for (var source : snapshot.sources()) {
                if ("PUBLICATION".equals(source.kind())) {
                    var hit = cache.computeIfAbsent(source.slug(), slug -> {
                        var pair = slug.split("/");
                        return retrieval.find(UUID.fromString(pair[0]), UUID.fromString(pair[1]));
                    });
                    if (hit.isEmpty()) return null;
                    passages.add(hit.get());
                } else {
                    var card = catalog.entries().stream().filter(c -> c.slug().equals(source.slug())).findFirst();
                    if (card.isEmpty()) return null;
                    cards.add(card.get());
                }
            }
            var current = new PortalSources(cards, passages);
            return current.stamps().equals(snapshot.sources()) ? current : null;
        }
    }
}
