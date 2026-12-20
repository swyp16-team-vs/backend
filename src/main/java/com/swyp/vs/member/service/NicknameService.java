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
import org.hibernate.exception.ConstraintViolationException;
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
     * 로그인한 회원의 닉네임을 변경한다.
     */
    @Transactional
    public ChangeNicknameResponse changeNickname(long memberId, ChangeNicknameRequest request) {
        try {
            Member member = memberRepository
                    .findById(memberId)
                    .orElseThrow(() -> new BusinessException(CommonErrorCode.COMMON_NOT_FOUND));

            String nickname = request.nickname();

            // 동일한 닉네임으로 재요청하면 기존 결과를 반환한다.
            if (member.getNickname().equals(nickname)) {
                return ChangeNicknameResponse.from(member);
            }

            validateNickname(nickname); // 중복 확인

            member.changeNickname(nickname); // 변경!

            // 서비스 내부에서 닉네임 고유 제약 위반을 확인한다.
            memberRepository.flush();

            return ChangeNicknameResponse.from(member);

        } catch (DataIntegrityViolationException e) {
            if (isNicknameDuplicate(e)) {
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
     * 허용된 단어 조합과 닉네임 중복 여부를 검증한다.
     */
    private void validateNickname(String nickname) {
        if (nicknameWordRepository.countMatchingNickname(nickname) == 0) {
            throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_CONFIRMATION_INVALID);
        }

        if (memberRepository.existsByNickname(nickname)) {
            throw new BusinessException(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE);
        }
    }
    /**
     * 회원 닉네임 UNIQUE 제약 위반인지 확인한다.
     */
    private boolean isNicknameDuplicate(DataIntegrityViolationException exception) {
        Throwable cause = exception;

        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                String constraintName = violation.getConstraintName();

                return constraintName != null
                        && (constraintName.equals("uk_member_nickname")
                                || constraintName.endsWith(".uk_member_nickname"));
            }

            cause = cause.getCause();
        }

        return false;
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
