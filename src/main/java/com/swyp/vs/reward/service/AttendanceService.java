package com.swyp.vs.reward.service;

import com.swyp.vs.activity.ServerEventLog;
import com.swyp.vs.reward.AttendanceRecorder;
import com.swyp.vs.reward.domain.Attendance;
import com.swyp.vs.reward.domain.BadgeCode;
import com.swyp.vs.reward.domain.PointAction;
import com.swyp.vs.reward.repository.AttendanceRepository;
import com.swyp.vs.reward.service.PointLedger.Entry;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AttendanceService implements AttendanceRecorder {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int STREAK_DAYS = 7;

    private final AttendanceRepository attendances;
    private final ServerEventLog serverEvents;
    private final PointLedger ledger;
    private final BadgeGranter badges;
    private final RewardProperties properties;
    private final Clock clock;

    @Override
    @Transactional
    public void attendToday(long memberId, long deviceId) {
        attend(memberId, deviceId, false);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void attendOnSignup(long memberId, long deviceId, boolean firstBonusEligible) {
        attend(memberId, deviceId, firstBonusEligible);
    }

    private void attend(long memberId, long deviceId, boolean withFirstBonus) {
        Instant now = clock.instant();
        LocalDate today = LocalDate.ofInstant(now, KST);

        // 인증 요청마다 호출되므로, 이미 출석한 날은 PK 조회 한 번으로 끝낸다.
        if (attendances.existsById(new Attendance.Id(memberId, today))) {
            return;
        }
        if (attendances.insertIgnore(memberId, today, now) == 0) {
            return;
        }

        var settings = properties.attendance();
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry(PointAction.ATTENDANCE, settings.daily()));
        if (withFirstBonus) {
            entries.add(new Entry(PointAction.FIRST_ATTENDANCE, settings.first()));
        }
        boolean seventhStreakDay = isSeventhStreakDay(memberId, today);
        if (seventhStreakDay) {
            entries.add(new Entry(PointAction.ATTENDANCE_STREAK_7, settings.streak7()));
        }

        long eventId = serverEvents.recordAttendance(memberId, deviceId, today, now);
        ledger.grant(memberId, null, eventId, entries, now);
        if (seventhStreakDay) {
            badges.grant(memberId, EnumSet.of(BadgeCode.ATTENDANCE_STREAK_7), now);
        }
    }

    /**
     * 직전 6일이 모두 출석이고 7일 전은 결석이면 오늘이 연속 7일째다.
     * 연속 기록마다 정확히 7일째에만 참이라 14일째에는 주지 않고, 끊긴 뒤 새로 7일을 채우면 다시 준다.
     */
    private boolean isSeventhStreakDay(long memberId, LocalDate today) {
        Set<LocalDate> dates =
                new HashSet<>(attendances.findDatesBetween(memberId, today.minusDays(STREAK_DAYS), today.minusDays(1)));
        for (int daysAgo = 1; daysAgo < STREAK_DAYS; daysAgo++) {
            if (!dates.contains(today.minusDays(daysAgo))) {
                return false;
            }
        }
        return !dates.contains(today.minusDays(STREAK_DAYS));
    }
}
