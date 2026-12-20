package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ShareLink;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.ShareTokenResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ShareLinkRepository;
import com.swyp.vs.reward.BadgeAwarder;
import com.swyp.vs.reward.UnlockedBadge;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 공유 토큰을 (공유자, 사연)마다 하나만 발급한다.
 *
 * <p>동시 요청은 UNIQUE (poll, member), (poll, device)로 막는다. 제약 위반이 난 트랜잭션은 롤백되므로, 새 트랜잭션에서 한 번 더 처리해 먼저 저장된 토큰을 돌려준다.
 * 그래서 클래스에 @Transactional을 두지 않고 트랜잭션을 직접 나눈다.
 */
@Service
@RequiredArgsConstructor
public class ShareTokenService {

    private static final Logger log = LoggerFactory.getLogger(ShareTokenService.class);

    private final PollRepository polls;
    private final ShareLinkRepository shareLinks;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final BadgeAwarder badges;

    /**
     * @param memberId 로그인 공유자면 회원 id, 아니면 null
     * @param deviceId 공유자 기기 id
     */
    public ShareTokenResponse issue(String slug, Long memberId, long deviceId) {
        Issued issued;
        try {
            issued = transaction.execute(status -> issueOnce(slug, memberId, deviceId));
        } catch (DataIntegrityViolationException e) {
            issued = transaction.execute(status -> issueOnce(slug, memberId, deviceId));
        }
        if (!issued.linkedToMember()) {
            return ShareTokenResponse.withoutBadges(issued.token());
        }
        return new ShareTokenResponse(issued.token(), awardFirstShare(memberId));
    }

    /** 발급은 커밋된 뒤라 뱃지 처리가 실패해도 토큰은 그대로 돌려준다. */
    private List<UnlockedBadge> awardFirstShare(long memberId) {
        try {
            return badges.awardFirstShare(memberId);
        } catch (RuntimeException e) {
            log.warn("first share badge failed", e);
            return List.of();
        }
    }

    /** @param linkedToMember 이번 요청으로 토큰이 회원에게 처음 연결됐는지 (새 발급 또는 기기 토큰에 회원 연결) */
    private record Issued(String token, boolean linkedToMember) {}

    private Issued issueOnce(String slug, Long memberId, long deviceId) {
        long pollId = getSharablePoll(slug).getId();

        if (memberId != null) {
            Optional<ShareLink> byMember = shareLinks.findByPollIdAndSharerMemberId(pollId, memberId);
            if (byMember.isPresent()) {
                return new Issued(byMember.get().getToken(), false);
            }
        }

        Optional<ShareLink> byDevice = shareLinks.findByPollIdAndSharerDeviceId(pollId, deviceId);
        if (byDevice.isPresent()) {
            ShareLink link = byDevice.get();
            // 이미 다른 회원이 먼저 연결했으면 0건이 바뀌고, 토큰은 그대로 돌려준다.
            boolean linked = memberId != null
                    && link.getSharerMemberId() == null
                    && shareLinks.linkMember(link.getId(), memberId) == 1;
            return new Issued(link.getToken(), linked);
        }

        String token = shareLinks
                .saveAndFlush(ShareLink.create(pollId, deviceId, memberId, clock.instant()))
                .getToken();
        return new Issued(token, memberId != null);
    }

    private Poll getSharablePoll(String slug) {
        Poll poll = polls.findBySlug(slug).orElseThrow(() -> new BusinessException(PollErrorCode.POLL_NOT_FOUND));
        if (poll.getVisibility() == Visibility.DELETED) {
            throw new BusinessException(PollErrorCode.POLL_DELETED);
        }
        if (poll.getVisibility() != Visibility.PUBLIC) {
            throw new BusinessException(PollErrorCode.POLL_HIDDEN);
        }
        return poll;
    }
}
