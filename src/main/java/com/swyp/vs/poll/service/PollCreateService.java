package com.swyp.vs.poll.service;

import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.ModerationQuery.StoryText;
import com.swyp.vs.poll.domain.AiVerdictStatus;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.response.CreatePollResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** 사연 등록. 순서는 입력 검증, 텍스트 검사, 쓰기 트랜잭션이다. 텍스트 검사가 외부 AI를 최대 10초 기다리므로 이 서비스에는 트랜잭션을 걸지 않는다. */
@Service
@RequiredArgsConstructor
public class PollCreateService {

    private final PollRegistrar registrar;
    private final ModerationQuery moderation;

    public CreatePollResponse create(long memberId, long deviceId, CreatePollRequest request) {
        PollRegistrar.validateReasons(request);
        StoryText story = new StoryText(request.title(), request.optionA(), request.optionB(), request.body());
        List<String> reasonBodies =
                request.reasonOptions().stream().map(ReasonOptionInput::body).toList();

        registrar.checkDailyLimit(memberId);
        RegistrationCheck check = moderation.checkForRegistration(memberId, story, reasonBodies);
        Poll poll = registrar.register(memberId, deviceId, request, check.reviewReason());
        return CreatePollResponse.from(poll, AiVerdictStatus.PENDING, check.privacyWarning());
    }
}
