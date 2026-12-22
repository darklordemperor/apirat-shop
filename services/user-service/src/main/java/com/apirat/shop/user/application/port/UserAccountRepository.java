package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.UserAccount;
import java.util.List;
import java.util.Optional;

public interface UserAccountRepository {

    Optional<UserAccount> findByKeycloakSub(String keycloakSub);

    UserAccount upsertFromIdentity(UserAccount candidate);

    List<UserAccount> findAll(int limit, int offset);
}
