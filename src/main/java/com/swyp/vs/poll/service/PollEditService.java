package com.swyp.vs.poll.service;

import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.dto.response.EditPollResponse;
import com.swyp.vs.poll.service.PollEditor.CheckTarget;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 글쓴이가 투표 전의 내 사연을 수정한다.
 *
 * <p>외부 AI 검사를 기다리는 동안 DB 연결과 사연 잠금을 쥐지 않도록 이 서비스에는 트랜잭션을 걸지 않는다.
 * 검사 중에 들어온 첫 투표, 삭제, 다른 수정은 {@link PollEditor#save}가 사연 행을 잠근 뒤 다시 확인한다.
 */
@Service
@RequiredArgsConstructor
public class PollEditService {

    private final PollEditor editor;
    private final ModerationQuery moderation;

    public EditPollResponse edit(long memberId, String slug, EditPollRequest request) {
        CheckTarget target = editor.prepare(memberId, slug, request);
        List<String> reasonBodies = request.reasonOptions() == null
                ? List.of()
                : request.reasonOptions().stream().map(ReasonOptionInput::body).toList();
        RegistrationCheck check = moderation.checkForEdit(memberId, target.changed(), target.edited(), reasonBodies);
        return editor.save(memberId, slug, request, target, check);
    }
}
