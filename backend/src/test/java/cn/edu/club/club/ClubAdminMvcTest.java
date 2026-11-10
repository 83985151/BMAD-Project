package cn.edu.club.club;

import cn.edu.club.security.*;
import cn.edu.club.account.AccountRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ClubAdminController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class, SecurityExceptionHandler.class, ClubExceptionHandler.class})
class ClubAdminMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean ClubService clubs;
    @MockitoBean AccountRepository accounts;
    AuthenticatedUser principal(UserRole role) { return new AuthenticatedUser(1,"tester","",role,AccountStatus.ACTIVE); }
    @Test void anonymousAndWrongRolesCannotReadOrWrite() throws Exception {
        mvc.perform(get("/api/admin/clubs")).andExpect(status().isUnauthorized());
        for (var role : List.of(UserRole.STUDENT, UserRole.CLUB_MANAGER)) {
            mvc.perform(get("/api/admin/club-managers").with(user(principal(role)))).andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/clubs").with(user(principal(role))).with(csrf()).contentType("application/json").content("{\"name\":\"X\"}")).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/clubs/2").with(user(principal(role))).with(csrf()).contentType("application/json").content("{\"name\":\"X\"}")).andExpect(status().isForbidden());
            mvc.perform(post("/api/admin/clubs/2/disable").with(user(principal(role))).with(csrf())).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/club-managers/2/membership").with(user(principal(role))).with(csrf()).contentType("application/json").content("{\"clubId\":null}")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(clubs);
    }
    @Test void adminNeedsCsrfAndIdsAreStrings() throws Exception {
        mvc.perform(post("/api/admin/clubs").with(user(principal(UserRole.ADMIN))).contentType("application/json").content("{\"name\":\"X\"}")).andExpect(status().isForbidden());
        when(clubs.create("X",null)).thenReturn(new ClubRepository.Club(9007199254740993L,"X","","ACTIVE"));
        mvc.perform(post("/api/admin/clubs").with(user(principal(UserRole.ADMIN))).with(csrf()).contentType("application/json").content("{\"name\":\"X\"}")).andExpect(status().isCreated()).andExpect(jsonPath("$.clubId").value("9007199254740993"));
    }
    @Test void managerProjectionHasOnlyNecessaryFields() throws Exception {
        when(clubs.managers()).thenReturn(List.of(new ClubRepository.Manager(9007199254740993L,"manager","DISABLED",7L)));
        mvc.perform(get("/api/admin/club-managers").with(user(principal(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$[0].userId").value("9007199254740993")).andExpect(jsonPath("$[0].clubId").value("7")).andExpect(jsonPath("$[0].passwordHash").doesNotExist());
    }
    @Test void assignmentAcceptsExplicitNullAndRejectsNumericOrMissingId() throws Exception {
        mvc.perform(put("/api/admin/club-managers/2/membership").with(user(principal(UserRole.ADMIN))).with(csrf()).contentType("application/json").content("{\"clubId\":null}")).andExpect(status().isNoContent());
        verify(clubs).assign(2,null);
        for (String body : List.of("{}","{\"clubId\":3}","{\"clubId\":\"9223372036854775808\"}")) {
            mvc.perform(put("/api/admin/club-managers/2/membership").with(user(principal(UserRole.ADMIN))).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        }
        verifyNoMoreInteractions(clubs);
    }
    @Test void businessConflictsAndMissingResourcesKeepTheirCodes() throws Exception {
        when(clubs.update(7,"X",null)).thenThrow(new ClubFailure(409,"CLUB_NAME_CONFLICT","duplicate"));
        mvc.perform(put("/api/admin/clubs/7").with(user(principal(UserRole.ADMIN))).with(csrf()).contentType("application/json").content("{\"name\":\"X\"}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLUB_NAME_CONFLICT"));
        when(clubs.disable(8)).thenThrow(ClubFailure.missing());
        mvc.perform(post("/api/admin/clubs/8/disable").with(user(principal(UserRole.ADMIN))).with(csrf())).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
