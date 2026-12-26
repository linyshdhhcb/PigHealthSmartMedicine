package com.linyi.pighealth.ai.controller;

import com.linyi.pighealth.ai.dto.PortalQuestion;
import com.linyi.pighealth.ai.service.PublicKnowledgeAnswers;
import com.linyi.pighealth.ai.vo.PortalAnswer;
import com.linyi.pighealth.knowledge.vo.PublicPassage;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicKnowledgeAnswerController {
    private final PublicKnowledgeAnswers answers;

    public PublicKnowledgeAnswerController(PublicKnowledgeAnswers answers) {
        this.answers = answers;
    }

    @GetMapping("/api/v1/me/knowledge-passages/{buildId}/{chunkId}")
    public ResponseEntity<PublicPassage> passage(@PathVariable UUID buildId, @PathVariable UUID chunkId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(answers.passage(buildId, chunkId));
    }

    @PostMapping("/api/v1/me/knowledge-answers")
    public PortalAnswer ask(@RequestBody PortalQuestion input) {
        return answers.ask(input);
    }
}
