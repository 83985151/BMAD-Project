package cn.edu.club.account;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import cn.edu.club.security.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.security.access.AccessDeniedException;
import java.util.List;

@ExtendWith(MockitoExtension.class)
class AccountAdministrationServiceTest {
    @Mock AccountRepository accounts;
    @Mock AccessAuthorizer access;
    @Mock SessionRevocationService sessions;
    @InjectMocks AccountAdministrationService service;

    private void admin() { when(access.requireRole(UserRole.ADMIN)).thenReturn(new CurrentUser(1, "admin", UserRole.ADMIN, AccountStatus.ACTIVE)); }
    private AccountRepository.AccountRecord record(long id, String role, String status) { return new AccountRepository.AccountRecord(id,"user"+id,"secret",role,status); }

    @Test void rejectsSelfDisableAndInvalidStatus() {
        admin(); when(accounts.findById(1)).thenReturn(Optional.of(record(1,"ADMIN","ACTIVE")));
        assertEquals("CANNOT_DISABLE_SELF", assertThrows(AccountStatusException.class,()->service.changeStatus(1,"DISABLED")).getMessage());
        assertEquals("INVALID_ACCOUNT_STATUS", assertThrows(AccountStatusException.class,()->service.changeStatus(2,"ADMIN")).getMessage());
    }

    @Test void preservesLastAdminAndMakesSameStatusNoOp() {
        admin(); when(accounts.findById(2)).thenReturn(Optional.of(record(2,"ADMIN","ACTIVE"))); when(accounts.lockAndCountActiveAdministrators()).thenReturn(1);
        assertEquals("LAST_ACTIVE_ADMIN", assertThrows(AccountStatusException.class,()->service.changeStatus(2,"DISABLED")).getMessage());
        when(accounts.findById(3)).thenReturn(Optional.of(record(3,"STUDENT","DISABLED")));
        assertEquals("DISABLED", service.changeStatus(3,"DISABLED").accountStatus()); verify(accounts,never()).updateStatus(3,"DISABLED");
    }

    @Test void updatesOnlyStatusAndReturnsNoPassword() {
        admin(); when(accounts.findById(3)).thenReturn(Optional.of(record(3,"STUDENT","ACTIVE")));
        var result=service.changeStatus(3,"DISABLED");
        verify(accounts).updateStatus(3,"DISABLED"); assertEquals("3",result.userId()); assertEquals("STUDENT",result.role()); assertEquals("DISABLED",result.accountStatus());
    }

    @Test void revokesSessionsOnlyAfterCommit() {
        admin(); when(accounts.findById(3)).thenReturn(Optional.of(record(3,"STUDENT","ACTIVE")));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.changeStatus(3,"DISABLED");
            verify(sessions,never()).revokeAll(3);
            TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
            verify(sessions).revokeAll(3);
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
    }

    @Test void rollbackDoesNotRevokeSessions() {
        admin(); when(accounts.findById(3)).thenReturn(Optional.of(record(3,"STUDENT","ACTIVE")));
        TransactionSynchronizationManager.initSynchronization();
        try {
            service.changeStatus(3,"DISABLED");
            TransactionSynchronizationManager.getSynchronizations().forEach(
                    synchronization -> synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            verify(sessions,never()).revokeAll(3);
        } finally { TransactionSynchronizationManager.clearSynchronization(); }
    }

    @Test void listRequiresAdminAndReturnsSafeViews() {
        admin();
        when(accounts.findAll()).thenReturn(List.of(record(3,"STUDENT","ACTIVE")));

        var result = service.list();

        verify(access).requireRole(UserRole.ADMIN);
        assertEquals(List.of(new AccountAdministrationService.AccountView("3","user3","STUDENT","ACTIVE")), result);
    }

    @Test void listPropagatesNonAdminDenialWithoutQueryingAccounts() {
        when(access.requireRole(UserRole.ADMIN)).thenThrow(new AccessDeniedException("ACCESS_DENIED"));

        assertThrows(AccessDeniedException.class, service::list);

        verify(accounts, never()).findAll();
    }
}
