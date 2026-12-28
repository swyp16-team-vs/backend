package com.swyp.vs.member.service;

import org.hibernate.exception.ConstraintViolationException;

/**
 * 닉네임 저장하고 실패났을 때, "방금 저장이 실패한 이유가 닉네임 중복 때문인지" 를 확인
 * 다른 회원이 같은 닉네임을 이미 사용 중(uk_member_nickname) -> true
 * 그 외(ex. 데드락)-> false
 */
final class NicknameConstraint {

    private NicknameConstraint() {}

    static boolean isDuplicate(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation) {
                String name = violation.getConstraintName();
                if (name != null && (name.equals("uk_member_nickname") || name.endsWith(".uk_member_nickname"))) {
                    return true;
                }
            }
        }
        return false;
    }
}
