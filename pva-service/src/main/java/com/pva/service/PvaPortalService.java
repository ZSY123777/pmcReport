package com.pva.service;

import com.pva.PvaUploadAccess;
import com.pva.portal.PvaPageCatalog;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
public class PvaPortalService {

    public List<Map<String, Object>> listPages() {
        return PvaPageCatalog.allPages();
    }

    public Map<String, Object> myVisiblePages(String username) {
        String name = username == null ? "" : username.trim();
        LinkedHashSet<String> keys = new LinkedHashSet<String>();
        if (!name.isEmpty()) {
            keys.addAll(PvaPageCatalog.viewPageKeys());
            if (PvaUploadAccess.canUpload(name)) {
                keys.add(PvaPageCatalog.UPLOAD_PAGE);
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("pageKeys", new ArrayList<String>(keys));
        out.put("service", "pva");
        out.put("canUpload", Boolean.valueOf(PvaUploadAccess.canUpload(name)));
        return out;
    }
}
