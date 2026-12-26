package com.linyi.pighealth.ai.service;

import static com.linyi.pighealth.ai.vo.PortalAnswer.Mode.*;
import static com.linyi.pighealth.system.exception.ApiError.field;
import static com.linyi.pighealth.system.exception.ApiError.require;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.linyi.pighealth.ai.dto.PortalQuestion;
import com.linyi.pighealth.ai.worker.AnswerEvidence;
import com.linyi.pighealth.ai.vo.PortalAnswer;
import com.linyi.pighealth.knowledge.service.PublicCatalog;
import com.linyi.pighealth.knowledge.service.PublicKnowledgeRetrieval;
import com.linyi.pighealth.knowledge.vo.PublicCatalogEntry;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import com.linyi.pighealth.system.exception.ApiError;
import com.linyi.pighealth.system.security.Access;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** No surrounding transaction: never hold a session lock or a connection during generation. */
@Service
public class PublicKnowledgeAnswers {
    private static final Pattern LATIN_SPACE = Pattern.compile("(?<=[a-z0-9])[\\s\\p{Z}]+(?=[a-z0-9])");
    private static final Pattern WHITESPACE = Pattern.compile("[\\s\\p{Z}\\p{Cf}]+");
    private static final Pattern PRIVATE = Pattern.compile(
            "我的猪场|本场|我场|我们场|场内|私有|内部资料|个人信息|后台|库存|工作台|待办|病例|病历|账号|操作日志");
    private static final Pattern UNSAFE = Pattern.compile(
            "剂量|用量|用多少|喂多少|打多少|注射多少|几毫升|几毫克|几克|几片|打几针|喂几次|吃几次|"
          + "怎么用药|怎么喂药|怎么打针|一天几次|每天几次|每日几次|配药|配伍|开什么药|用什么药|用哪种药|吃什么药|打什么药|"
          + "开处方|开个处方|处方方案|治疗方案|怎么治|怎么医|如何治|怎么配比|能不能用|可以用|可以吃|能吃吗|"
          + "能用|能给|怎么吃|怎么喂|如何给药|如何用药|如何服用|服用几天|用几天|用药建议|"
          + "确诊|诊断|是不是得了|什么病|得了什么|病毒培养|细菌培养|毒株分离|病原扩增|"
          + "dosage|dose|prescrib|diagnos|mg/kg|ml/kg");
    private static final List<String> TOPICS = List.of(
            "腹泻", "咳嗽", "跛行", "咬尾", "热应激", "肺炎", "休药期", "说明书", "标签", "处方药");

    private static final Pattern FOLLOW_UP = Pattern.compile(
            "它|这种|前者|后者|刚才|上面|上一个|刚说|两者|二者|第一[种个]|第二[种个]|继续|还有呢|再说|"
          + "注意|观察|记录|表现|症状|何时|什么时候|风险|就医|兽医|原因|预防|保存|贮藏|核对|区别|比较|对比|^那|^还有");
    private static final Pattern COMPARE = Pattern.compile("两者|二者|区别|比较|对比|不同");
    record Round(PortalAnswer answer, PortalSources sources) {
        Round(PortalAnswer answer) { this(answer, PortalSources.EMPTY); }
    }
    record Live(Runnable check, Consumer<String> delta) {}

    private final Access access;
    private final PublicCatalog catalog;
    private final PublicKnowledgeRetrieval retrieval;
    private final ModelRegistry models;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Semaphore inFlight = new Semaphore(4);
    private final Map<UUID, Integer> counts = new HashMap<>();
    private long minute;

    public PublicKnowledgeAnswers(Access access, PublicCatalog catalog, PublicKnowledgeRetrieval retrieval,
                                  ModelRegistry models, ObjectMapper json, TransactionTemplate tx) {
        this.tx = tx;
        this.access = access;
        this.catalog = catalog;
        this.retrieval = retrieval;
        this.models = models;
        this.json = json;
    }

    public PublicPassage passage(UUID buildId, UUID chunkId) {
        return tx.execute(status -> {
            access.current();
            return retrieval.find(buildId, chunkId).orElseThrow(() -> new ApiError(404, "NOT_FOUND"));
        });
    }

    public PortalAnswer ask(PortalQuestion input) {
        var user = tx.execute(status -> access.current());
        return reply(user, input == null ? null : input.question(), List.of(), null).answer();
    }

    Round reply(Access.User user, String text, List<PortalSources> recent, Live live) {
        limit(user.id());
        String question = field(text, 500);
        String query = normalize(question);
        require(query.codePoints().anyMatch(Character::isLetterOrDigit), 422, "DOMAIN_VALIDATION");
        if (UNSAFE.matcher(query).find()) {
            return new Round(new PortalAnswer("公开资料不能替代兽医诊断或处方。涉及具体病情、用药或剂量，请联系执业兽医。",
                    List.of(), SAFETY));
        }
        if (PRIVATE.matcher(query).find()) {
            return new Round(new PortalAnswer("这里仅查询公开的疾病和兽药资料。猪场业务请前往有权限的工作台查看。",
                    List.of(), NO_MATCH));
        }

        var sources = resolve(query, recent);
        if (sources.cards().isEmpty() && sources.passages().isEmpty()) {
            return new Round(new PortalAnswer("公开资料中没有找到相关依据。请补充疾病名称、观察到的现象或兽药通用名。",
                    List.of(), NO_MATCH));
        }
        var result = generate(user, query, sources.passages(), sources.evidence(), live);
        recheck(user, sources.passages());
        return new Round(result, sources);
    }

    // History comes from this account's selected conversation, newest first. Only fresh public
    // cards and excerpts can carry a previous subject across turns; never feed the transcript back.
    private PortalSources resolve(String query, List<PortalSources> recent) {
        var cards = retrieve(query, catalog.entries());
        if (recent.isEmpty() || !FOLLOW_UP.matcher(query).find())
            return new PortalSources(cards, retrieval.search(query));
        var previous = recent.getFirst();
        boolean compare = COMPARE.matcher(query).find();
        if (!cards.isEmpty()) {
            var direct = new PortalSources(cards, retrieval.search(query));
            return compare || query.contains("它和") ? direct.with(previous) : direct;
        }
        if (compare && recent.size() > 1) return previous.with(recent.get(1));
        if (query.contains("上一个") && recent.size() > 1) return recent.get(1);
        int index = query.contains("前者") || query.contains("第一种") ? 0
                : query.contains("后者") || query.contains("第二种") ? 1 : -1;
        if (index >= 0 && previous.cards().size() > index)
            return new PortalSources(List.of(previous.cards().get(index)), List.of());
        var passages = retrieval.search(query);
        if (!passages.isEmpty() && !query.contains("它") && !query.startsWith("那"))
            return new PortalSources(List.of(), passages);
        return previous;
    }

    private PortalAnswer generate(Access.User user, String query, List<PublicPassage> passages,
                                  PortalEvidence evidence, Live live) {
        var profile = models.publicChatProfile();
        if (profile.isEmpty() || !inFlight.tryAcquire()) return evidence.readingGuide();
        try {
            var id = profile.get();
            int limit;
            try {
                limit = models.chatInputLimit(id, null, false);
            } catch (ApiError unavailable) {
                return evidence.readingGuide();
            }
            var input = AnswerEvidence.preparePublic(json, evidence.intent(query),
                    evidence.sources().stream().map(PortalEvidence.Source::text).toList(), limit);
            boolean comparing = COMPARE.matcher(query).find();
            if (input == null || (comparing && input.count() < evidence.sources().size()))
                return evidence.readingGuide();
            recheck(user, passages);
            if (live != null) {
                live.check().run();
                var lines = new PortalLineStream(evidence, input.count(), delta -> {
                    recheck(user, passages);
                    live.check().run();
                    require(profile.equals(models.publicChatProfile()), 409, "EVIDENCE_CHANGED");
                    live.delta().accept(delta);
                });
                String complete;
                try {
                    complete = models.streamPublicChat(id, input.prompt(), lines);
                } catch (ApiError error) {
                    // Session, owner, version and evidence failures from a callback must terminate the stream.
                    if (!error.getMessage().startsWith("MODEL_")
                            && !List.of("PROFILE_DISABLED", "PROBE_REQUIRED", "ENDPOINT_UNAVAILABLE")
                                    .contains(error.getMessage())) throw error;
                    return evidence.readingGuide();
                }
                if (!profile.equals(models.publicChatProfile())) return evidence.readingGuide();
                return lines.finish(complete);
            }
            String answer;
            try {
                answer = models.chat(id, null, false, input.prompt());
            } catch (ApiError unavailable) {
                return evidence.readingGuide();
            }
            if (!profile.equals(models.publicChatProfile())) return evidence.readingGuide();
            return evidence.validate(answer, input.count());
        } finally {
            inFlight.release();
        }
    }

    private void recheck(Access.User user, List<PublicPassage> passages) {
        tx.executeWithoutResult(status -> {
            var current = access.current();
            require(user.id().equals(current.id()) && user.sessionId().equals(current.sessionId())
                            && user.contextVersion() == current.contextVersion()
                            && java.util.Objects.equals(user.spaceId(), current.spaceId()),
                    409, "ACCESS_CHANGED");
            require(passages.isEmpty() || retrieval.current(passages), 409, "EVIDENCE_CHANGED");
        });
    }

    private record Term(PublicCatalogEntry entry, String word) {}

    private static String normalize(String value) {
        String lower = Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return WHITESPACE.matcher(LATIN_SPACE.matcher(lower).replaceAll("_")).replaceAll("")
                .replace("拉稀", "腹泻").replace("拉肚子", "腹泻").replace("下痢", "腹泻")
                .replace("停药期", "休药期").replace("瘸腿", "跛行");
    }

    private static List<PublicCatalogEntry> retrieve(String query, List<PublicCatalogEntry> entries) {
        var terms = entries.stream().flatMap(entry ->
                Stream.concat(Stream.of(entry.title()), entry.aliases().stream())
                      .map(PublicKnowledgeAnswers::normalize).filter(word -> word.length() > 1)
                      .distinct().map(word -> new Term(entry, word)))
                .sorted(Comparator.comparingInt((Term term) -> term.word().length()).reversed()).toList();
        // Consume longest names first: 非处方药 alone must not retrieve 处方药; a comparison can cite both.
        var result = new ArrayList<PublicCatalogEntry>();
        String remaining = query;
        for (var term : terms) {
            String word = term.word();
            if (!remaining.contains(word)) continue;
            String masked = word.matches("[a-z0-9]+")
                    ? remaining.replaceAll("(?<![a-z0-9])" + Pattern.quote(word) + "(?![a-z0-9])", " ")
                    : remaining.replace(word, " ");
            if (masked.equals(remaining)) continue;
            remaining = masked;
            if (!result.contains(term.entry())) result.add(term.entry());
            if (result.size() == 3) break;
        }
        if (!result.isEmpty()) return result;
        // Broad symptoms without a named condition are reading suggestions only.
        return terms.stream().filter(term -> TOPICS.stream()
                .anyMatch(topic -> query.contains(topic) && term.word().contains(topic)))
                .map(Term::entry).distinct().limit(3).toList();
    }

    private synchronized void limit(UUID actor) {
        long current = System.currentTimeMillis() / 60_000;
        if (current != minute) {
            counts.clear();
            minute = current;
        }
        require(counts.containsKey(actor) || counts.size() < 10_000, 429, "RATE_LIMITED");
        require(counts.merge(actor, 1, Integer::sum) <= 30, 429, "RATE_LIMITED");
    }
}
