package com.aneto.registo_horas_service.registoHoras;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import static org.junit.jupiter.api.Assertions.*;

class HoursScopeTest {
    @Test void ownerUsesStableIdEvenForLegacyFilters() {
        var scope = new HoursScope("uuid-1","fixture",false);
        assertEquals("uuid-1",scope.filter("all"));
        assertEquals("uuid-1",scope.filter("fixture"));
        assertTrue(scope.permits("uuid-1"));
        assertFalse(scope.permits("fixture"));
        assertThrows(AccessDeniedException.class, () -> scope.filter("uuid-2"));
    }
    @Test void noUnauthenticatedAccess() {
        assertThrows(AccessDeniedException.class, HoursScope::current);
    }
    @Test void administratorCanQueryAll() {
        assertEquals("all",new HoursScope("uuid-1","fixture",true).filter("all"));
    }
}
