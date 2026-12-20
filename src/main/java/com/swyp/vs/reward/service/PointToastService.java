package com.swyp.vs.reward.service;

import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse.Item;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse.Toast;
import com.swyp.vs.reward.repository.PointRepository;
import com.swyp.vs.reward.repository.PointRepository.UntoastedPoint;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PointToastService {

    private final PointRepository points;

    /** 미수령 행을 잠근 뒤 수령 처리해, 여러 기기에서 동시에 불러도 같은 적립은 한 요청에만 돌려준다. */
    @Transactional
    public ClaimedPointToastsResponse claimToasts(long memberId) {
        List<UntoastedPoint> untoasted = points.lockUntoasted(memberId);
        if (untoasted.isEmpty()) {
            return new ClaimedPointToastsResponse(List.of());
        }
        points.markToasted(
                memberId, untoasted.stream().map(UntoastedPoint::getId).toList());

        // id 순으로 읽었으므로 삽입 순서를 지키는 맵이면 토스트와 항목이 모두 적립 순이 된다.
        Map<Long, List<Item>> byEvent = new LinkedHashMap<>();
        for (UntoastedPoint point : untoasted) {
            byEvent.computeIfAbsent(point.getSourceEventId(), id -> new ArrayList<>())
                    .add(new Item(point.getActionType(), point.getDelta()));
        }
        return new ClaimedPointToastsResponse(byEvent.values().stream()
                .map(items -> new Toast(items.stream().mapToInt(Item::points).sum(), List.copyOf(items)))
                .toList());
    }
}
