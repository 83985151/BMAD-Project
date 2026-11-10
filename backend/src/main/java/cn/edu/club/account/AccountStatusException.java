package cn.edu.club.account;

public class AccountStatusException extends RuntimeException {
    public AccountStatusException(String code) { super(code); }
}
