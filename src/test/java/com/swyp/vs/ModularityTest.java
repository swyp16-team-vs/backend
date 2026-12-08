package com.swyp.vs;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTest {

    @Test
    void 도메인은_공개_타입으로만_접근하고_순환_의존이_없다() {
        ApplicationModules.of(VsApplication.class).verify();
    }
}
