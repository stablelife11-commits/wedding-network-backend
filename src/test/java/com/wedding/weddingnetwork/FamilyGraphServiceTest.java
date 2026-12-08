package com.wedding.weddingnetwork;

import com.wedding.weddingnetwork.dto.LinkRelativeRequest;
import com.wedding.weddingnetwork.dto.RelationPathResponse;
import com.wedding.weddingnetwork.dto.TreeNodeResponse;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.entity.UserAccount;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.repository.UserAccountRepository;
import com.wedding.weddingnetwork.security.AuthenticatedUser;
import com.wedding.weddingnetwork.service.FamilyGraphService;
import com.wedding.weddingnetwork.service.PersonService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class FamilyGraphServiceTest {

    @Autowired
    private PersonRepository personRepository;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private FamilyGraphService familyGraphService;

    @Autowired
    private PersonService personService;

    @AfterEach
    void clearSecurity() {
        SecurityContextHolder.clearContext();
    }

    private void authenticateAs(Person person, String role) {
        UserAccount acc = userAccountRepository.findByPersonId(person.getPersonId())
                .orElseGet(() -> userAccountRepository.save(UserAccount.builder()
                        .personId(person.getPersonId())
                        .phoneE164(person.getPhoneNumber())
                        .role(role)
                        .isVerified(true)
                        .isActive(true)
                        .build()));
        AuthenticatedUser principal = new AuthenticatedUser(
                acc.getAccountId(), person.getPersonId(), acc.getPhoneE164(), role, person.getHubId());
        var auth = new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @Test
    void parentlessSiblingLinkingUsesSiblingGroupIdAndBfsFindsMultiHopPath() {
        Person p1 = personRepository.save(Person.builder()
                .fullName("Rohan Gupta")
                .gender("MALE")
                .phoneNumber("+919800000001")
                .build());
        authenticateAs(p1, "USER");

        // Link parentless brother -> creates shared sibling_group_id
        TreeNodeResponse treeAfterSib = familyGraphService.linkOrCreateRelative(
                p1.getPersonId(),
                LinkRelativeRequest.builder()
                        .relationType("BROTHER")
                        .fullName("Mohan Gupta")
                        .birthYear((short) 1998)
                        .build());

        assertEquals(1, treeAfterSib.getSiblingsCount());
        assertEquals(1, treeAfterSib.getBrothers().size());
        Long mohanId = treeAfterSib.getBrothers().getFirst().getPersonId();

        // Add father to Rohan -> then add spouse to Mohan -> 3+ hop BFS between Rohan and Mohan's wife
        TreeNodeResponse treeAfterFather = familyGraphService.linkOrCreateRelative(
                p1.getPersonId(),
                LinkRelativeRequest.builder()
                        .relationType("FATHER")
                        .fullName("Suresh Gupta")
                        .birthYear((short) 1965)
                        .build());
        Long fatherId = treeAfterFather.getFather().getPersonId();

        Person mohan = personRepository.findById(mohanId).orElseThrow();
        mohan.setPhoneNumber("+919800000002");
        personRepository.save(mohan);
        authenticateAs(mohan, "USER");

        TreeNodeResponse mohanTree = familyGraphService.linkOrCreateRelative(
                mohanId,
                LinkRelativeRequest.builder()
                        .relationType("SPOUSE")
                        .fullName("Pooja Gupta")
                        .gender("FEMALE")
                        .build());
        Long poojaId = mohanTree.getSpouses().getFirst().getPersonId();

        // BFS from Father -> Rohan -> Mohan -> Pooja (3 hops)
        RelationPathResponse path = familyGraphService.findRelationPath(fatherId, poojaId);
        assertTrue(path.isConnected());
        assertTrue(path.getHops() >= 2 && path.getHops() <= 4);
        assertFalse(path.getSteps().isEmpty());
    }

    @Test
    void circularAncestryRejectedViaRecursiveCte() {
        Person grandFather = personRepository.save(Person.builder()
                .fullName("Grandpa Verma")
                .gender("MALE")
                .phoneNumber("+919800000010")
                .build());
        Person father = personRepository.save(Person.builder()
                .fullName("Father Verma")
                .gender("MALE")
                .fatherId(grandFather.getPersonId())
                .phoneNumber("+919800000011")
                .build());
        Person child = personRepository.save(Person.builder()
                .fullName("Child Verma")
                .gender("MALE")
                .fatherId(father.getPersonId())
                .phoneNumber("+919800000012")
                .build());

        authenticateAs(grandFather, "SUPER_ADMIN");

        // Trying to set grandFather.fatherId = child.personId creates a 3-node cycle
        assertThrows(BadRequestException.class, () ->
                personService.validateParentingAndAncestry(grandFather.getPersonId(), child.getPersonId(), null));
    }
}

