package com.poi.macroinject;

import com.poi.portal.PortalPageCatalog;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MacroInjectPermissionCatalogTest {

    @Test
    void pageIsAssignableButNotInDefaultRole() {
        assertTrue(PortalPageCatalog.allAssignablePageKeys().contains("macroInject"));
        assertFalse(PortalPageCatalog.defaultRolePageKeys().contains("macroInject"));
        boolean listed = PortalPageCatalog.allPages().stream()
                .anyMatch(row -> "macroInject".equals(String.valueOf(row.get("pageKey"))));
        assertTrue(listed);
    }
}
