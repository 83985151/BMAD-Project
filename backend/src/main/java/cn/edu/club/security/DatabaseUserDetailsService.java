package cn.edu.club.security;

import cn.edu.club.account.AccountRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final AccountRepository accounts;

    public DatabaseUserDetailsService(AccountRepository accounts) { this.accounts = accounts; }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return accounts.findByUsername(username)
                .map(account -> new AuthenticatedUser(account.userId(), account.username(), account.passwordHash(),
                        UserRole.fromDatabase(account.roleCode()), AccountStatus.fromDatabase(account.accountStatus())))
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
    }
}
