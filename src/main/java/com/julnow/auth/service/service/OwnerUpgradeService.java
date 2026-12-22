package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.auth.upgrade.UpgradeResponse;

public interface OwnerUpgradeService {

    // A tenant becomes an owner and the free trial starts. Works once per user
    UpgradeResponse upgrade(Long userId);
}
