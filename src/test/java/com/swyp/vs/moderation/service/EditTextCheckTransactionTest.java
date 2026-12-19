package com.swyp.vs.moderation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.ai.AiTextClient;
import com.swyp.vs.ai.service.AiMemberFixture;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.moderation.ModerationQuery;
import com.swyp.vs.moderation.ModerationQuery.RegistrationCheck;
import com.swyp.vs.moderation.ModerationQuery.ReviewReason;
import com.swyp.vs.moderation.ModerationQuery.StoryText;
import com.swyp.vs.moderation.exception.ModerationErrorCode;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class EditTextCheckTransactionTest {
    @Autowired
    private ModerationQuery moderation;

    @Autowired
    private TransactionTemplate transactions;

    @Autowired
    private JdbcTemplate jdbc;

    @MockitoBean
    private AiTextClient client;

    @BeforeEach
    void prepare() {
        AiMemberFixture.create(jdbc);
    }

    @AfterEach
    void cleanup() {
        AiMemberFixture.delete(jdbc);
    }

    private RegistrationCheck edit() {
        return transactions.execute(tx -> {
            // 사연 수정에서 검사 전에 읽어 둔 MySQL 스냅샷을 재현한다.
            jdbc.queryForObject("select count(*) from ai_call where member_id = ?", Long.class, AiMemberFixture.ID);
            StoryText story = new StoryText("점심은 어디서 먹을까요?", "집", "식당", "시간이 넉넉해요.");
            return moderation.checkForEdit(AiMemberFixture.ID, story, story, List.of());
        });
    }

    private String status() {
        return jdbc.queryForObject("select status from ai_call where member_id = ?", String.class, AiMemberFixture.ID);
    }

    @Test
    void 수정_검사를_통과하면_기록이_완료된다() {
        when(client.generateJson(any())).thenReturn("{\"meaningless\":false}");
        assertThat(edit().reviewReason()).isNull();
        assertThat(status()).isEqualTo("READY");
    }

    @Test
    void 외부_오류는_검토_대상으로_돌려주고_실패를_기록한다() {
        when(client.generateJson(any())).thenThrow(new IllegalStateException());
        assertThat(edit().reviewReason()).isEqualTo(ReviewReason.AI_FAILED);
        assertThat(status()).isEqualTo("FAILED");
    }

    @Test
    void 수정이_거절돼_롤백되어도_검사_완료는_남는다() {
        when(client.generateJson(any())).thenReturn("{\"meaningless\":true}");
        assertThatThrownBy(this::edit)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode())
                                .isEqualTo(ModerationErrorCode.MODERATION_MEANINGLESS_CONTENT));
        assertThat(status()).isEqualTo("READY");
    }
}
