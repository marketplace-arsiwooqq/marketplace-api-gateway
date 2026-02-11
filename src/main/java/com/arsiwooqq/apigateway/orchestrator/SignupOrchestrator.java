package com.arsiwooqq.apigateway.orchestrator;

import com.arsiwooqq.apigateway.client.AuthServiceClient;
import com.arsiwooqq.apigateway.client.AuthServiceGrpcClient;
import com.arsiwooqq.apigateway.client.UserServiceGrpcClient;
import com.arsiwooqq.apigateway.dto.SignupRequest;
import com.arsiwooqq.apigateway.dto.SignupResponse;
import com.arsiwooqq.apigateway.dto.UserCreateRequest;
import com.arsiwooqq.apigateway.mapper.RequestMapper;
import com.arsiwooqq.apigateway.mapper.UserGrpcMapper;
import com.arsiwooqq.authservice.generated.Auth;
import com.arsiwooqq.userservice.generated.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

@Service
@Slf4j
@RequiredArgsConstructor
public class SignupOrchestrator {
    private final RequestMapper requestMapper;
    private final AuthServiceGrpcClient authServiceGrpcClient;
    private final UserServiceGrpcClient userServiceGrpcClient;
    private final UserGrpcMapper userGrpcMapper;
    private final AuthServiceClient authServiceClient;

    public Mono<SignupResponse> orchestrateSignup(SignupRequest request) {
        var authSignupRequest = requestMapper.toAuthSignupRequest(request);
        var userCreateRequest = requestMapper.toUserCreateRequest(request);

        return authServiceClient.signup(authSignupRequest)
                .doOnNext(response -> log.debug("Auth service response: {}", response))
                .flatMap(authSignupResponse ->
                        createUser(userCreateRequest, authSignupResponse.getData().userId())
                        .doOnNext(response -> log.debug("User service response: {}", response))
                        .map(userGrpcResponse ->
                                requestMapper.toSignupResponse(authSignupResponse.getData(),
                                        userGrpcMapper.toResponse(userGrpcResponse)))
                        .onErrorResume(e -> {
                            var id = authSignupResponse.getData().userId();
                            log.error("Error creating user, rolling back auth user with id: {}", id);
                            return rollback(id).then(Mono.error(e));
                        })
                )
                .doOnNext(response -> log.info("Signup orchestration completed successfully: {}", response));
    }

    private Mono<User.UserResponse> createUser(UserCreateRequest request, String userId) {
        return userServiceGrpcClient.create(userGrpcMapper.toGrpcRequest(request, userId));
    }

    private Mono<Auth.DeleteUserResponse> rollback(String userId) {
        return authServiceGrpcClient.delete(userId)
                .doOnError(e -> log.error("Error rolling back signing up user with id: {}", userId))
                .onErrorResume(e -> Mono.empty());
    }
}
