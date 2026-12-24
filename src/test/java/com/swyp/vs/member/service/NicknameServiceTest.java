package com.swyp.vs.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;

import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.member.domain.Member;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.exception.MemberErrorCode;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.member.repository.NicknameWordRepository;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.CannotAcquireLockException;

@ExtendWith(MockitoExtension.class)
class NicknameServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final String CURRENT = "침착한 토끼";
    private static final String TARGET = "공정한 수달";

    @Mock
    private MemberRepository members;

    @Mock
    private NicknameWordRepository nicknameWords;

    @Mock
    private Member member;

    @InjectMocks
    private NicknameService service;

    @BeforeEach
    void setUp() {
        given(nicknameWords.lockNicknameGuard(TARGET)).willReturn(Optional.of(TARGET));
        given(members.findByIdForSessionUpdate(MEMBER_ID)).willReturn(Optional.of(member));
        given(member.getNickname()).willReturn(CURRENT);
        given(nicknameWords.countMatchingNickname(TARGET)).willReturn(1L);
        given(members.existsByNickname(TARGET)).willReturn(false);
    }

    @Test
    void 저장_중_데드락이_나면_이미_사용_중으로_응답한다() {
        var deadlock = lockFailure(1213);
        willThrow(deadlock).given(members).flush();

        var e = catchThrowableOfType(BusinessException.class, this::change);

        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_ALREADY_IN_USE);
        assertThat(e).hasCause(deadlock);
    }

    @Test
    void 데드락이_아닌_잠금_오류는_확인_불가로_응답하고_원인을_남긴다() {
        var timeout = lockFailure(1205);
        willThrow(timeout).given(members).flush();

        var e = catchThrowableOfType(BusinessException.class, this::change);

        assertThat(e.getErrorCode()).isEqualTo(MemberErrorCode.MEMBER_NICKNAME_CONFIRMATION_UNAVAILABLE);
        assertThat(e).hasCause(timeout);
    }

    private void change() {
        service.changeNickname(MEMBER_ID, new ChangeNicknameRequest(TARGET));
    }

    private static CannotAcquireLockException lockFailure(int mysqlErrorCode) {
        return new CannotAcquireLockException(
                "lock failure", new SQLException("lock failure", "40001", mysqlErrorCode));
    }
}
