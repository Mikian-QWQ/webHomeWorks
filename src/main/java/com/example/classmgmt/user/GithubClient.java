package com.example.classmgmt.user;

import java.net.URI;

public interface GithubClient {
    record Device(String deviceCode, String userCode, String verificationUri, int expiresIn, int interval) {}
    record Identity(long id, String login) {}
    record Result(String error, Identity identity) {}

    boolean available();
    Device start();
    Result poll(String deviceCode);
    URI authorize(String state, String challenge);
    Identity callback(String code, String verifier);
}
