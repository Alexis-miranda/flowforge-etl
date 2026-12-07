package com.flowforge.etl.api.system;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/system")
public class SystemController {

    private final SystemInfoService systemInfo;

    public SystemController(SystemInfoService systemInfo) {
        this.systemInfo = systemInfo;
    }

    @GetMapping("/info")
    public SystemInfoService.SystemInfo info() {
        return systemInfo.info();
    }
}
