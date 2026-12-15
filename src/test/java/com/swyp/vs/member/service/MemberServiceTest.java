package com.swyp.vs.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.swyp.vs.member.domain.Level;
import com.swyp.vs.member.domain.Member;
import com.swyp.vs.member.dto.request.ChangeProfileImageRequest;
import com.swyp.vs.member.dto.response.ChangeProfileImageResponse;
import com.swyp.vs.member.dto.response.MemberProfileResponse;
import com.swyp.vs.member.dto.response.MyPollCountResponse;
import com.swyp.vs.member.repository.ConsentRepository;
import com.swyp.vs.member.repository.LevelRepository;
import com.swyp.vs.member.repository.MemberRepository;
import com.swyp.vs.poll.PollQuery;
import com.swyp.vs.reward.RewardQuery;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long LEVEL_ID = 4L;

    @Mock
    private MemberRepository members;

    @Mock
    private ConsentRepository consents;

    @Mock
    private LevelRepository levels;

    @Mock
    private NicknameGenerator nicknameGenerator;

    @Mock
    private RewardQuery rewards;

    @Mock
    private PollQuery polls;

    @Mock
    private Member member;

    @Mock
    private Level currentLevel;

    @Mock
    private Level nextLevel;

    @InjectMocks
    private MemberService memberService;

    @Test
    void 내_정보를_조회한다() {
        given(members.findById(MEMBER_ID)).willReturn(Optional.of(member));
        given(member.getNickname()).willReturn("공정한 햄스터");
        given(member.getImgProfile()).willReturn(3);
        given(member.getLevelId()).willReturn(LEVEL_ID);

        given(levels.findById(LEVEL_ID)).willReturn(Optional.of(currentLevel));
        given(currentLevel.getLevelNumber()).willReturn(4);
        given(currentLevel.getName()).willReturn("노련한 배심원");

        given(levels.findAllByOrderByLevelNumberAsc()).willReturn(List.of(currentLevel, nextLevel));
        given(nextLevel.getLevelNumber()).willReturn(5);
        given(nextLevel.getName()).willReturn("명판관");
        given(nextLevel.getMinPoints()).willReturn(1_300);

        given(rewards.getTotalPoints(MEMBER_ID)).willReturn(837);

        MemberProfileResponse response = memberService.getMyProfile(MEMBER_ID);

        assertThat(response.nickname()).isEqualTo("공정한 햄스터");
        assertThat(response.imgProfile()).isEqualTo(3);
        assertThat(response.level()).isEqualTo(4);
        assertThat(response.levelName()).isEqualTo("노련한 배심원");
        assertThat(response.totalPoints()).isEqualTo(837);
        assertThat(response.nextLevelName()).isEqualTo("명판관");
        assertThat(response.pointsToNextLevel()).isEqualTo(463);
    }

    @Test
    void 최고_레벨이면_다음_레벨_정보가_null이다() {
        given(members.findById(MEMBER_ID)).willReturn(Optional.of(member));
        given(member.getNickname()).willReturn("공정한 햄스터");
        given(member.getImgProfile()).willReturn(3);
        given(member.getLevelId()).willReturn(LEVEL_ID);

        given(levels.findById(LEVEL_ID)).willReturn(Optional.of(currentLevel));
        given(currentLevel.getLevelNumber()).willReturn(7);
        given(currentLevel.getName()).willReturn("명판관");

        given(levels.findAllByOrderByLevelNumberAsc()).willReturn(List.of(currentLevel));
        given(rewards.getTotalPoints(MEMBER_ID)).willReturn(5_000);

        MemberProfileResponse response = memberService.getMyProfile(MEMBER_ID);

        assertThat(response.imgProfile()).isEqualTo(3);
        assertThat(response.nextLevelName()).isNull();
        assertThat(response.pointsToNextLevel()).isNull();
    }

    @Test
    void 내가_작성한_공개_사연_개수를_조회한다() {
        given(polls.countPublicPollsByAuthorId(MEMBER_ID)).willReturn(3);

        MyPollCountResponse response = memberService.getMyPollCount(MEMBER_ID);

        assertThat(response.pollCount()).isEqualTo(3);
        then(polls).should().countPublicPollsByAuthorId(MEMBER_ID);
    }

    @Test
    void 공개_사연이_없으면_0을_반환한다() {
        given(polls.countPublicPollsByAuthorId(MEMBER_ID)).willReturn(0);

        MyPollCountResponse response = memberService.getMyPollCount(MEMBER_ID);

        assertThat(response.pollCount()).isZero();
    }

    @Test
    void 프로필_이미지를_변경한다() {
        ChangeProfileImageRequest request = new ChangeProfileImageRequest(9);

        given(members.findById(MEMBER_ID)).willReturn(Optional.of(member));

        given(member.getImgProfile()).willReturn(9);

        ChangeProfileImageResponse response = memberService.changeProfileImage(MEMBER_ID, request);

        assertThat(response.imgProfile()).isEqualTo(9);
    }
}
