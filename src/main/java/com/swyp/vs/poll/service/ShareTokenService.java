package com.swyp.vs.poll.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.poll.domain.Poll;
import com.swyp.vs.poll.domain.ShareLink;
import com.swyp.vs.poll.domain.Visibility;
import com.swyp.vs.poll.dto.response.ShareTokenResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.repository.PollRepository;
import com.swyp.vs.poll.repository.ShareLinkRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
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

    private final PollRepository polls;
    private final ShareLinkRepository shareLinks;
    private final TransactionTemplate transaction;
    private final Clock clock;

    /**
     * @param memberId 로그인 공유자면 회원 id, 아니면 null
     * @param deviceId 공유자 기기 id. visitor_id 쿠키가 없으면 null이고 400으로 거절한다
     */
    public ShareTokenResponse issue(String slug, Long memberId, Long deviceId) {
        if (deviceId == null) {
            // 첫 요청에서 기기를 확보하는 방문자 필터(#63)가 들어오면 생기지 않는 경우다.
            throw new BusinessException(CommonErrorCode.COMMON_BAD_REQUEST);
        }
        String token;
        try {
            token = transaction.execute(status -> issueOnce(slug, memberId, deviceId));
        } catch (DataIntegrityViolationException e) {
            token = transaction.execute(status -> issueOnce(slug, memberId, deviceId));
        }
        // 첫 공유 뱃지는 리워드 구현 후 처리한다. 그전까지는 빈 배열이다.
        return ShareTokenResponse.withoutBadges(token);
    }

    private String issueOnce(String slug, Long memberId, long deviceId) {
        long pollId = getSharablePoll(slug).getId();

        if (memberId != null) {
            Optional<ShareLink> byMember = shareLinks.findByPollIdAndSharerMemberId(pollId, memberId);
            if (byMember.isPresent()) {
                return byMember.get().getToken();
            }
        }

        Optional<ShareLink> byDevice = shareLinks.findByPollIdAndSharerDeviceId(pollId, deviceId);
        if (byDevice.isPresent()) {
            ShareLink link = byDevice.get();
            if (memberId != null && link.getSharerMemberId() == null) {
                // 이미 다른 회원이 먼저 연결했으면 0건이 바뀌고, 토큰은 그대로 돌려준다.
                shareLinks.linkMember(link.getId(), memberId);
            }
            return link.getToken();
        }

        return shareLinks
                .saveAndFlush(ShareLink.create(pollId, deviceId, memberId, clock.instant()))
                .getToken();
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
