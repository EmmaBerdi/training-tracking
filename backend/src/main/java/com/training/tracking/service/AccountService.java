package com.training.tracking.service;

import com.training.tracking.domain.User;
import com.training.tracking.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Profile changes the logged-in user makes to their own account. */
@Service
public class AccountService {

    private final UserRepository userRepository;

    public AccountService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Other devices see the new name with their next refresh, whose response carries it. */
    @Transactional
    public String changeDisplayName(Long userId, String displayName) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
        user.setDisplayName(displayName);
        userRepository.save(user);
        return user.getDisplayName();
    }
}
