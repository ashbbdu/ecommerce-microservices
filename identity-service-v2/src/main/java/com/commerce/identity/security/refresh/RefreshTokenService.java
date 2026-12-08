package com.commerce.identity.security.refresh;

import com.commerce.identity.user.UserEntity;

public interface RefreshTokenService {
    IssuedRefreshToken issueNew(UserEntity user);
    IssuedRefreshToken rotate(String rawRefreshToken);
    void revoke(String rawRefreshToken);
}
