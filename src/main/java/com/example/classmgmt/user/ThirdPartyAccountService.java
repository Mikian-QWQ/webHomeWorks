package com.example.classmgmt.user;

import com.example.classmgmt.user.AccountService.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ThirdPartyAccountService {
    private final ThirdPartyAccountMapper links;
    private final AccountService accounts;

    public ThirdPartyAccountService(ThirdPartyAccountMapper links, AccountService accounts) {
        this.links = links;
        this.accounts = accounts;
    }

    Long lookup(GithubClient.Identity identity) {
        return links.lookup(Long.toString(identity.id()));
    }

    @Transactional
    public Profile bind(GithubClient.Identity identity, Credentials input, boolean create) {
        var user = create ? accounts.register(input) : accounts.authenticate(input);
        try {
            links.insert(user.id(), Long.toString(identity.id()), identity.login());
        } catch (DuplicateKeyException conflict) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "GitHub 或本地账号已绑定，请重新登录。");
        }
        return user;
    }

    public String githubLogin(long userId) {
        return links.githubLogin(userId);
    }

    @Transactional
    public void unlinkGithub(long userId) {
        if (links.unlinkGithub(userId) == 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "当前账号没有绑定 GitHub。");
    }
}
