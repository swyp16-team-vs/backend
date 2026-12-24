package com.swyp.vs.member.service;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.exception.CommonErrorCode;
import com.swyp.vs.member.domain.Member;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.dto.response.ChangeNicknameResponse;
import com.swyp.vs.member.dto.response.IssueNicknameCandidateResponse;
import com.swyp.vs.member.exception.MemberErrorCode;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.member.repository.NicknameWordRepository;
import java.sql.SQLException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NicknameService {

    private static final int MYSQL_DEADLOCK = 1213;

    private final NicknameGenerator nicknameGenerator;
    private final MemberRepository memberRepository;
    private final NicknameWordRepository nicknameWordRepository;

    /**
     * 사용 가능한 랜덤 닉네임 후보를 발급한다.
     */
    public IssueNicknameCandidateResponse issueNicknameCandidate() {
        try {
            String nickname = nicknameGenerator
                    .findAvailable()
                    .orElseThrow(() -> new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CANDIDATES_EXHAUSTED));

            return IssueNicknameCandidateResponse.from(nickname);

        } catch (DataAccessException | IllegalStateException e) {
            throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CANDIDATE_UNAVAILABLE);
        }
    }
    /**
     * 닉네임 변경할 때(회원가입 경우X), 로그인한 회원만
     * 목표 닉네임 guard 잠금 -> 본인 회원행 잠금
     * -> 현재 닉네임과 같으면 200
     * -> guard 존재 확인, 다른 회원 점유 여부 확인
     * -> 변경 후 flush
     */
    @Transactional
    public ChangeNicknameResponse changeNickname(long memberId, ChangeNicknameRequest request) {
        try {
            String nickname = request.nickname();

            // 같은 닉네임을 요청한 트랜잭션은 member 를 수정하기 전에 여기서 대기한다.
            var guard = nicknameWordRepository.lockNicknameGuard(nickname);

            Member member = memberRepository
                    .findByIdForSessionUpdate(memberId) // 회원 행 lock -> 같은 회원이 여러 요청을 하는 경우를 대비
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.COMMON_NOT_FOUND));

            // 동일한 닉네임으로 재요청하면 기존 결과를 반환한다.
            if (member.getNickname().equals(nickname)) {
                return ChangeNicknameResponse.from(member);
            }

            if (nicknameWordRepository.countMatchingNickname(nickname) == 0) {
                throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CONFIRMATION_INVALID);
            }

            // 유효한 조합인데 guard 에 없으면 초기 데이터 누락. 잠금 없이 저장하지 않는다.
            if (guard.isEmpty()) {
                throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CONFIRMATION_UNAVAILABLE);
            }

            // 닉네임 중복 여부 판단 -> 409 반환
            if (memberRepository.existsByNickname(nickname)) {
                throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE);
            }

            member.changeNickname(nickname); // 닉네임 변경

            // 서비스 내부에서 닉네임 고유 제약 위반을 확인한다.
            memberRepository.flush();
            return ChangeNicknameResponse.from(member);

        } catch (DataIntegrityViolationException e) {
            if (NicknameConstraint.isDuplicate(e)) {
                throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE, e);
            }
            throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CONFIRMATION_UNAVAILABLE, e);

        } catch (DataAccessException e) {
            // 같은 닉네임을 동시에 저장하면 유니크 인덱스에서 데드락이 날 수 있어 중복과 같게 응답한다.
            if (isDeadlock(e)) {
                throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE, e);
            }

            throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CONFIRMATION_UNAVAILABLE, e);
        }
    }

    /**
     * MySQL 데드락(오류 코드 1213)인지 확인한다.
     */
    private boolean isDeadlock(DataAccessException exception) {
        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof SQLException sql && sql.getErrorCode() == MYSQL_DEADLOCK) {
                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }
}
