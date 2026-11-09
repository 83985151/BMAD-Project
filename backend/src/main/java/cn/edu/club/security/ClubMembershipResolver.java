package cn.edu.club.security;

@FunctionalInterface
public interface ClubMembershipResolver {
    Long findClubIdByUserId(long userId);
}
