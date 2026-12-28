package com.aneto.registo_horas_service.security;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.handler.MappedInterceptor;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PilotExpiryGuardTest {
    private static final String DIARY = "/api/v1/training/diary";
    private final UUID user = UUID.randomUUID();
    private boolean training, unavailable;
    private final TrialExpiryGuard guard = new TrialExpiryGuard(null) {
        @Override boolean entitled(UUID actor, String plan) {
            assertEquals(user, actor);
            if (unavailable) throw new DataAccessResourceFailureException("test");
            return training && plan.equals("PLANOS_TREINOS");
        }
    };
    private static class Routes extends InterceptorRegistry {
        java.util.List<Object> entries() { return getInterceptors(); }
    }

    private Object check(String path, boolean free, int expected) throws Exception {
        var request = new MockHttpServletRequest("GET",path);
        request.setUserPrincipal(user::toString);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE,path);
        org.springframework.web.util.ServletRequestPathUtils.parseAndCache(request);
        TrialExpiryGuard.PilotDiary bean = () -> free;
        var handler = new HandlerMethod(bean,TrialExpiryGuard.PilotDiary.class.getMethod("freePilotEnabled"));
        var response = new MockHttpServletResponse();
        var routes = new Routes();
        guard.addInterceptors(routes);
        for (Object entry : routes.entries()) {
            var route = (MappedInterceptor) entry;
            if (route.matches(request)) route.preHandle(request,response,handler);
        }
        assertEquals(expected,response.getStatus(),path);
        return request.getAttribute(TrialExpiryGuard.WORKOUTS);
    }

    @Test void onlyKnownPilotOperationsDelegateToDiaryOwnership() throws Exception {
        assertEquals(false,check(DIARY,true,200));
        for (var suffix : new String[]{"/access","/foods","/meals","/water","/pilot/quota","/pilot/consent","/export","/plus/analyses"})
            check(DIARY+suffix,true,200);
        check(DIARY,false,403);
        check(DIARY+"/plans",true,403);
        check(DIARY+"/future",true,403);
        check("/api/v1/training/history",true,403);
        training=true;
        assertEquals(true,check(DIARY,true,200));
        check(DIARY+"/plans",true,200);
    }

    @Test void trainingOutageCannotExposeWorkoutsOrBlockNutrition() throws Exception {
        unavailable=true;
        assertEquals(false,check(DIARY,true,200));
        check(DIARY+"/plans",true,503);
    }
}
