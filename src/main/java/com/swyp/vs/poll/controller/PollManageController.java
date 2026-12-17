package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.poll.service.PollDeleteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 글쓴이 본인의 사연 관리. 로그인이 필요하다. */
@RestController
@RequestMapping("/api/v1/polls/{slug}")
@RequiredArgsConstructor
public class PollManageController {

    private final PollDeleteService pollDeleteService;

    /** 이미 삭제된 사연도 204로 응답한다. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePoll(@LoginUser AuthenticatedMember member, @PathVariable String slug) {
        pollDeleteService.delete(member.memberId(), slug);
    }
}
