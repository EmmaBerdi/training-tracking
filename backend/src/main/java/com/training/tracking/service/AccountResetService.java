package com.training.tracking.service;

import com.training.tracking.domain.User;
import com.training.tracking.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** A user starting over: everything they trained with goes, the account stays signed in. */
@Service
public class AccountResetService {

    private final UserRepository userRepository;
    private final AccountDataService accountDataService;
    private final PasswordEncoder passwordEncoder;

    public AccountResetService(UserRepository userRepository,
                               AccountDataService accountDataService,
                               PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.accountDataService = accountDataService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * Under the same row lock as a plan save, so none lands halfway through. The state revision moves
     * on, so another device's next save is refused with 409 and reads the empty state first.
     */
    @Transactional
    public void reset(Long userId, String password) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "account is not active");
        }
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "current password is wrong");
        }
        accountDataService.deleteTrainingData(userId);
        user.setStateRevision(user.getStateRevision() + 1);
        userRepository.save(user);
    }
}
