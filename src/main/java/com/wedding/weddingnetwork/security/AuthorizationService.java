package com.wedding.weddingnetwork.security;

import com.wedding.weddingnetwork.entity.Event;
import com.wedding.weddingnetwork.entity.FamilyHub;
import com.wedding.weddingnetwork.entity.Invitation;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.ForbiddenException;
import com.wedding.weddingnetwork.exception.UnauthorizedException;
import com.wedding.weddingnetwork.repository.UserAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AuthorizationService {

    private final UserAccountRepository userAccountRepository;

    public AuthenticatedUser requireCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new UnauthorizedException("Authentication required");
        }
        return user;
    }

    public AuthenticatedUser getCurrentUserOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUser user) {
            return user;
        }
        return null;
    }

    public boolean isSuperAdmin(AuthenticatedUser user) {
        return user != null && "SUPER_ADMIN".equalsIgnoreCase(user.role());
    }

    public boolean isHubAdminForHub(AuthenticatedUser user, Long hubId) {
        return user != null
                && hubId != null
                && "HUB_ADMIN".equalsIgnoreCase(user.role())
                && Objects.equals(user.hubId(), hubId);
    }

    public boolean canViewUnmaskedPhone(AuthenticatedUser viewer, Person target) {
        if (viewer == null || target == null) {
            return false;
        }
        if (isSuperAdmin(viewer)) {
            return true;
        }
        if (Objects.equals(viewer.personId(), target.getPersonId())) {
            return true;
        }
        return isHubAdminForHub(viewer, target.getHubId());
    }

    public void assertCanEditPerson(Person target) {
        AuthenticatedUser viewer = requireCurrentUser();
        if (isSuperAdmin(viewer)) {
            return;
        }
        if (Objects.equals(viewer.personId(), target.getPersonId())) {
            return;
        }
        if (isHubAdminForHub(viewer, target.getHubId())) {
            return;
        }
        // Allow editing unverified family relatives who do not yet have a registered UserAccount
        boolean hasAccount = userAccountRepository.findByPersonId(target.getPersonId()).isPresent();
        if (!hasAccount) {
            return;
        }
        throw new ForbiddenException("You are not authorized to modify this person's profile");
    }

    public void assertCanManageHub(FamilyHub hub) {
        AuthenticatedUser viewer = requireCurrentUser();
        if (isSuperAdmin(viewer)) {
            return;
        }
        if (Objects.equals(hub.getHeadPersonId(), viewer.personId())) {
            return;
        }
        if (isHubAdminForHub(viewer, hub.getHubId())) {
            return;
        }
        throw new ForbiddenException("You are not authorized to modify this family hub");
    }

    public void assertCanManageEvent(Event event) {
        AuthenticatedUser viewer = requireCurrentUser();
        if (isSuperAdmin(viewer)) {
            return;
        }
        if (Objects.equals(event.getHostPersonId(), viewer.personId())) {
            return;
        }
        if (isHubAdminForHub(viewer, event.getHostHubId())) {
            return;
        }
        throw new ForbiddenException("You are not authorized to manage this event");
    }

    public void assertCanUpdateRsvp(Invitation invitation, Event event) {
        AuthenticatedUser viewer = requireCurrentUser();
        if (isSuperAdmin(viewer)) {
            return;
        }
        if (Objects.equals(invitation.getPersonId(), viewer.personId())) {
            return;
        }
        if (Objects.equals(event.getHostPersonId(), viewer.personId())
                || isHubAdminForHub(viewer, event.getHostHubId())) {
            return;
        }
        throw new ForbiddenException("You are not authorized to update this RSVP");
    }
}

