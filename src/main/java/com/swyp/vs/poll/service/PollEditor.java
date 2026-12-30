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

/** 사연 수정의 DB 작업. 외부 AI 검사와 분리해 트랜잭션을 짧게 둔다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PollEditor {

    private final PollRepository polls;
    private final ReasonOptionRepository reasons;
    private final AiVerdictRepository verdicts;
    private final PollVoteReader pollVoteReader;
    private final ModerationQuery moderation;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    /** 잠금 없이 하는 사전 확인. 거절될 요청에 AI 검사 횟수를 쓰지 않는다. 읽기 전용이라 바꾼 값은 저장되지 않는다. */
    CheckTarget prepare(long memberId, String slug, EditPollRequest request) {
        Poll poll = polls.findBySlug(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        StoryText changed = apply(poll, memberId, request, clock.instant());
        return new CheckTarget(changed, storyOf(poll));
    }

    /**
     * 사연 행을 잠그고 모든 조건을 다시 확인한 뒤 저장한다. 첫 투표도 같은 행을 잠그므로 먼저 잠근 쪽이 이긴다. 잠금 순서는 사연 행, 판결 행이다.
     * 잠금보다 먼저 일반 조회를 하면 투표 수를 그 시점의 스냅샷으로 읽으므로 잠금을 첫 조회로 둔다.
     */
    @Transactional
    EditPollResponse save(
            long memberId, String slug, EditPollRequest request, CheckTarget checked, RegistrationCheck check) {
        Poll poll = polls.findBySlugForUpdate(slug).orElseThrow(() -> new BusinessException(POLL_NOT_FOUND));
        Instant now = clock.instant();
        boolean contentChanged = poll.changesContent(request.toEdit());
        boolean storyChanged = hasText(apply(poll, memberId, request, now));
        if (storyChanged && !checked.covers(storyOf(poll))) {
            throw new BusinessException(POLL_EDIT_CONFLICT);
        }

        if (request.reasonOptions() != null) {
            reasons.deleteByPollId(poll.getId());
            reasons.saveAll(ReasonOptions.build(poll, poll.getJudgeType(), request.reasonOptions()));
        }
        AiVerdict verdict = verdicts.findByIdForUpdate(poll.getId())
                .orElseThrow(() -> new IllegalStateException("ai verdict missing: pollId=" + poll.getId()));
        if (contentChanged && verdict.restartForEdit(poll.getRevision(), now)) {
            // 커밋 뒤에 AI 판결 생성이 시작된다.
            events.publishEvent(new AiVerdictRequested(poll.getId()));
        }
        // 같은 수정이 먼저 저장됐으면 검토 대상 기록도 그 요청이 남겼다.
        if (storyChanged && check.reviewReason() != null) {
            moderation.queueForReview(poll.getId(), poll.getSlug(), check.reviewReason());
        }
        return EditPollResponse.from(
                poll,
                verdict.getStatus(),
                check.privacyWarning(),
                reasons.findByPollIdOrderBySideAscDisplayOrderAsc(poll.getId()));
    }

    /**
     * 수정할 수 있는지 확인하고 사연에 반영한다.
     *
     * @return 바뀐 사연 문구. 바뀌지 않은 항목은 null
     */
    private StoryText apply(Poll poll, long memberId, EditPollRequest request, Instant now) {
        if (poll.isDeleted()) {
            throw new BusinessException(POLL_DELETED);
        }
        if (!Long.valueOf(memberId).equals(poll.getAuthorId())) {
            throw new BusinessException(POLL_NOT_AUTHOR);
        }
        poll.requireEditable(hasVotes(poll), now);

        PollEdit edit = request.toEdit();
        List<ReasonOptionInput> reasonInputs = request.reasonOptions();
        if (poll.changesContent(edit) && reasonInputs == null) {
            throw new BusinessException(
                    CommonErrorCode.COMMON_VALIDATION_FAILED,
                    List.of(new ValidationError("reasonOptions", "내용을 바꾸면 이유 선택지를 함께 보내 주세요.")));
        }
        if (reasonInputs != null) {
            JudgeType judgeType = edit.judgeType() == null ? poll.getJudgeType() : edit.judgeType();
            ReasonOptions.validate(judgeType, reasonInputs);
        }

        // 바꾸기 전 값과 비교해야 하므로 반영하기 전에 정한다.
        StoryText changed = new StoryText(
                changedText(poll.getTitle(), edit.title()),
                changedText(poll.getOptionA(), edit.optionA()),
                changedText(poll.getOptionB(), edit.optionB()),
                changedText(poll.getBody(), edit.body()));
        poll.edit(edit, now);
        return changed;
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

    private static boolean hasText(StoryText story) {
        return story.title() != null || story.optionA() != null || story.optionB() != null || story.body() != null;
    }

    private static StoryText storyOf(Poll poll) {
        return new StoryText(poll.getTitle(), poll.getOptionA(), poll.getOptionB(), poll.getBody());
    }

    /**
     * 검사할 문구
     *
     * @param changed 바뀐 사연 문구. 바뀌지 않은 항목은 null
     * @param edited 수정 후 사연 전체
     */
    record CheckTarget(StoryText changed, StoryText edited) {

        /** 저장할 사연이 AI가 검사한 사연과 같은지. 바뀐 문구가 없었으면 AI가 검사하지 않았다. */
        private boolean covers(StoryText story) {
            return hasText(changed)
                    && PollText.same(edited.title(), story.title())
                    && PollText.same(edited.optionA(), story.optionA())
                    && PollText.same(edited.optionB(), story.optionB())
                    && PollText.same(edited.body(), story.body());
        }
    }
}
