package com.linyi.pighealth.ai.controller;

import com.linyi.pighealth.ai.dto.PortalQuestion;
import com.linyi.pighealth.ai.service.PublicKnowledgeAnswers;
import com.linyi.pighealth.ai.vo.PortalAnswer;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PublicKnowledgeAnswerController {
    private final PublicKnowledgeAnswers answers;

    public PublicKnowledgeAnswerController(PublicKnowledgeAnswers answers) {
        this.answers = answers;
    }

    @PostMapping("/api/v1/me/knowledge-answers")
    public PortalAnswer ask(@RequestBody PortalQuestion input) {
        return answers.ask(input);
    }
}
