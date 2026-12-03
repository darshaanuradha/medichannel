package com.medichannel.backend.repository;

import com.medichannel.backend.entity.AccountStatus;

public record AuthenticatedUserView(String role, AccountStatus accountStatus) {
}
