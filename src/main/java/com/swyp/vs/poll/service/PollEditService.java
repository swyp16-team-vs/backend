package com.swyp.vs.poll.service;

import static com.swyp.vs.poll.exception.PollErrorCode.*;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.common.exception.ValidationError;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.ModerationQuery.StoryText;
import com.swyp.vs.poll.PollVoteReader;
import com.swyp.vs.poll.VoteTally;
import com.swyp.vs.poll.domain.AiVerdict;
import com.swyp.vs.poll.domain.AiVerdictRequested;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.PollEdit;
import com.swyp.vs.poll.domain.PollText;
import com.swyp.vs.poll.dto.request.CreatePollRequest.ReasonOptionInput;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.dto.response.EditPollResponse;
import com.swyp.vs.poll.repository.AiVerdictRepository;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ReasonOptionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 글쓴이가 투표 전의 내 사연을 수정한다.
 *
 * <p>사연 행을 잠근 채 검사부터 저장까지 한 트랜잭션에서 한다. 첫 투표도 같은 행을 잠그므로 먼저 잠근 쪽이 이긴다. 텍스트 검사의 AI 호출도 잠금 안에서 한다(명세).
 * 그동안 같은 사연의 첫 투표는 기다리지만 실패하지는 않는다. 잠금 순서는 사연 행, 판결 행이다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollEditService {

    private final PollRepository polls;
    private final ReasonOptionRepository reasons;
    private final AiVerdictRepository verdicts;
    private final PollVoteReader pollVoteReader;
    private final ModerationQuery moderation;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    @Transactional
    public EditPollResponse edit(long memberId, String slug, EditPollRequest request) {
        Poll poll = polls.findBySlugForUpdate(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        if (poll.isDeleted()) {
            throw new BusinessException(POLL_DELETED);
        }
        if (!Long.valueOf(memberId).equals(poll.getAuthorId())) {
            throw new BusinessException(POLL_NOT_AUTHOR);
        }
        Instant now = clock.instant();
        poll.requireEditable(hasVotes(poll), now);

        PollEdit edit = request.toEdit();
        boolean contentChanged = poll.changesContent(edit);
        List<ReasonOptionInput> reasonInputs = request.reasonOptions();
        if (contentChanged && reasonInputs == null) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError("reasonOptions", "내용을 바꾸면 이유 선택지를 함께 보내 주세요.")));
        }
        JudgeType judgeType = edit.judgeType() == null ? poll.getJudgeType() : edit.judgeType();
        if (reasonInputs != null) {
            ReasonOptions.validate(judgeType, reasonInputs);
        }

        // 검사할 문구를 바꾸기 전 값과 비교해 먼저 정한다.
        StoryText changed = new StoryText(
                changedText(poll.getTitle(), edit.title()),
                changedText(poll.getOptionA(), edit.optionA()),
                changedText(poll.getOptionB(), edit.optionB()),
                changedText(poll.getBody(), edit.body()));
        // 길이와 기한을 먼저 검증해 거절될 요청에 AI 검사 횟수를 쓰지 않는다. 검사에서 거절되면 트랜잭션과 함께 되돌린다.
        poll.edit(edit, now);
        List<String> reasonBodies = reasonInputs == null
                ? List.of()
                : reasonInputs.stream().map(ReasonOptionInput::body).toList();
        RegistrationCheck check = moderation.checkForEdit(
                memberId,
                changed,
                new StoryText(poll.getTitle(), poll.getOptionA(), poll.getOptionB(), poll.getBody()),
                reasonBodies);

        if (reasonInputs != null) {
            reasons.deleteByPollId(poll.getId());
            reasons.saveAll(ReasonOptions.build(poll, judgeType, reasonInputs));
        }
        AiVerdict verdict = verdicts.findByIdForUpdate(poll.getId())
                .orElseThrow(() -> new IllegalStateException("ai verdict missing: pollId=" + poll.getId()));
        if (contentChanged && verdict.restartForEdit(poll.getRevision(), now)) {
            // 커밋 뒤에 AI 판결 생성이 시작된다.
            events.publishEvent(new AiVerdictRequested(poll.getId()));
        }
        if (check.reviewReason() != null) {
            moderation.queueForReview(poll.getId(), poll.getSlug(), check.reviewReason());
        }
        return EditPollResponse.from(
                poll,
                verdict.getStatus(),
                check.privacyWarning(),
                reasons.findByPollIdOrderBySideAscDisplayOrderAsc(poll.getId()));
    }

    private boolean hasVotes(Poll poll) {
        return pollVoteReader
                        .tally(List.of(poll.getId()))
                        .getOrDefault(poll.getId(), VoteTally.EMPTY)
                        .total()
                > 0;
    }

    /** 바뀌지 않았으면 null. 공백과 줄바꿈만 다른 문구는 바뀌지 않은 것으로 본다. */
    private static String changedText(String current, String requested) {
        return requested == null || PollText.same(current, requested) ? null : requested;
    }
}
