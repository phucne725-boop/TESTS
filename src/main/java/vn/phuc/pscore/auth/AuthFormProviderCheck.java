
package vn.phuc.pscore.auth;

import java.util.Set;

public interface AuthFormProviderCheck {

    AuthFormProviderStatus check(
            AuthFormProvider provider,
            Set<AuthFormProviderCapability> capabilities
    );
}
