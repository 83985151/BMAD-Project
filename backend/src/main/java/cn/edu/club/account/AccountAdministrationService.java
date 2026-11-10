package cn.edu.club.account;

import cn.edu.club.security.*;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class AccountAdministrationService {
    private final AccountRepository accounts; private final AccessAuthorizer access; private final SessionRevocationService sessions;
    public AccountAdministrationService(AccountRepository accounts, AccessAuthorizer access, SessionRevocationService sessions) { this.accounts=accounts; this.access=access; this.sessions=sessions; }
    public List<AccountView> list() { access.requireRole(UserRole.ADMIN); return accounts.findAll().stream().map(AccountView::from).toList(); }
    @Transactional
    public AccountView changeStatus(long targetId, String requested) {
        CurrentUser actor=access.requireRole(UserRole.ADMIN); AccountStatus target;
        try { target=AccountStatus.fromDatabase(requested); } catch (RuntimeException e) { throw new AccountStatusException("INVALID_ACCOUNT_STATUS"); }
        AccountRepository.AccountRecord account=accounts.findById(targetId).orElseThrow(ResourceNotFoundException::new);
        if (target==AccountStatus.DISABLED && account.userId()==actor.userId()) throw new AccountStatusException("CANNOT_DISABLE_SELF");
        AccountStatus current=AccountStatus.fromDatabase(account.accountStatus());
        if (current==target) return AccountView.from(account);
        if (target==AccountStatus.DISABLED && UserRole.fromDatabase(account.roleCode())==UserRole.ADMIN && accounts.lockAndCountActiveAdministrators()<=1) throw new AccountStatusException("LAST_ACTIVE_ADMIN");
        accounts.updateStatus(targetId, target.name());
        if (target==AccountStatus.DISABLED) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() { @Override public void afterCommit(){ sessions.revokeAll(targetId); } });
            else sessions.revokeAll(targetId);
        }
        return new AccountView(Long.toString(account.userId()), account.username(), account.roleCode(), target.name());
    }
    public record AccountView(String userId, String username, String role, String accountStatus) { static AccountView from(AccountRepository.AccountRecord a){ return new AccountView(Long.toString(a.userId()),a.username(),a.roleCode(),a.accountStatus()); } }
}
