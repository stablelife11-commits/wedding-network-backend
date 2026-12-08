package com.wedding.weddingnetwork.service;

import com.wedding.weddingnetwork.dto.*;
import com.wedding.weddingnetwork.entity.Marriage;
import com.wedding.weddingnetwork.entity.Person;
import com.wedding.weddingnetwork.exception.BadRequestException;
import com.wedding.weddingnetwork.exception.ResourceNotFoundException;
import com.wedding.weddingnetwork.repository.MarriageRepository;
import com.wedding.weddingnetwork.repository.PersonRepository;
import com.wedding.weddingnetwork.security.AuthenticatedUser;
import com.wedding.weddingnetwork.security.AuthorizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class FamilyGraphService {

    private static final int MAX_BFS_HOPS = 6;
    private static final int MAX_EXPLORED_NODES = 5000;

    private final PersonRepository personRepository;
    private final MarriageRepository marriageRepository;
    private final PersonService personService;
    private final PersonAddressService personAddressService;
    private final AuthorizationService authorizationService;

    @Transactional(readOnly = true)
    public TreeNodeResponse getPersonTree(Long personId) {
        Person person = personService.getActiveEntity(personId);
        AuthenticatedUser viewer = authorizationService.getCurrentUserOrNull();

        List<Person> children = personRepository.findActiveChildren(personId);
        List<Marriage> marriages = marriageRepository.findByHusbandIdOrWifeId(personId, personId);

        Set<Long> spouseIds = new LinkedHashSet<>();
        for (Marriage m : marriages) {
            Long spouseId = Objects.equals(m.getHusbandId(), personId) ? m.getWifeId() : m.getHusbandId();
            if (spouseId != null) {
                spouseIds.add(spouseId);
            }
        }

        Set<Long> idsToFetch = new HashSet<>(spouseIds);
        if (person.getFatherId() != null) idsToFetch.add(person.getFatherId());
        if (person.getMotherId() != null) idsToFetch.add(person.getMotherId());

        Map<Long, Person> personMap = idsToFetch.isEmpty()
                ? Collections.emptyMap()
                : personRepository.findActiveByIds(idsToFetch).stream()
                .collect(Collectors.toMap(Person::getPersonId, Function.identity()));

        Person father = person.getFatherId() != null ? personMap.get(person.getFatherId()) : null;
        Person mother = person.getMotherId() != null ? personMap.get(person.getMotherId()) : null;

        List<Person> spouses = spouseIds.stream()
                .map(personMap::get)
                .filter(Objects::nonNull)
                .toList();

        List<Person> allSiblings = Collections.emptyList();
        if (person.getFatherId() != null || person.getMotherId() != null || person.getSiblingGroupId() != null) {
            allSiblings = personRepository.findSiblings(
                    person.getFatherId(), person.getMotherId(), person.getSiblingGroupId(), personId);
        }

        List<PersonResponse> brothers = allSiblings.stream()
                .filter(s -> "MALE".equalsIgnoreCase(s.getGender()))
                .map(s -> personService.toResponse(s, null, viewer))
                .toList();

        List<PersonResponse> sisters = allSiblings.stream()
                .filter(s -> "FEMALE".equalsIgnoreCase(s.getGender()))
                .map(s -> personService.toResponse(s, null, viewer))
                .toList();

        List<PersonAddressResponse> addresses = personAddressService.getAddressesForPerson(personId);

        return TreeNodeResponse.builder()
                .person(personService.toResponse(person, addresses, viewer))
                .father(personService.toResponse(father, null, viewer))
                .mother(personService.toResponse(mother, null, viewer))
                .spouses(spouses.stream().map(s -> personService.toResponse(s, null, viewer)).toList())
                .brothers(brothers)
                .sisters(sisters)
                .siblingsCount(allSiblings.size())
                .children(children.stream().map(c -> personService.toResponse(c, null, viewer)).toList())
                .childrenCount(children.size())
                .addresses(addresses)
                .build();
    }

    @Transactional
    public TreeNodeResponse linkOrCreateRelative(Long personId, LinkRelativeRequest req) {
        Person user = personService.getActiveEntity(personId);
        authorizationService.assertCanEditPerson(user);

        String relationType = req.getRelationType().toUpperCase().trim();
        Person relative;

        if (req.getExistingRelativeId() != null) {
            if (req.getExistingRelativeId().equals(personId)) {
                throw new BadRequestException("A person cannot be linked as their own relative");
            }
            relative = personService.getActiveEntity(req.getExistingRelativeId());
        } else {
            if (req.getFullName() == null || req.getFullName().trim().isEmpty()) {
                throw new BadRequestException("Full name is required when creating a new relative");
            }
            String gender = resolveRelativeGender(relationType, req.getGender(), user.getGender());
            relative = personRepository.save(Person.builder()
                    .fullName(req.getFullName().trim())
                    .gender(gender)
                    .birthYear(req.getBirthYear())
                    .nativeLocationId(user.getNativeLocationId())
                    .currentLocationId(user.getCurrentLocationId())
                    .whatsappOptIn(false)
                    .isAlive(true)
                    .build());
        }

        switch (relationType) {
            case "FATHER" -> {
                if (relative.getGender() != null && !"MALE".equalsIgnoreCase(relative.getGender())) {
                    throw new BadRequestException("Father must have MALE gender");
                }
                personService.validateParentingAndAncestry(user.getPersonId(), relative.getPersonId(), user.getMotherId());
                user.setFatherId(relative.getPersonId());
                personRepository.save(user);
            }
            case "MOTHER" -> {
                if (relative.getGender() != null && !"FEMALE".equalsIgnoreCase(relative.getGender())) {
                    throw new BadRequestException("Mother must have FEMALE gender");
                }
                personService.validateParentingAndAncestry(user.getPersonId(), user.getFatherId(), relative.getPersonId());
                user.setMotherId(relative.getPersonId());
                personRepository.save(user);
            }
            case "BROTHER", "SISTER", "SIBLING" -> linkSiblings(user, relative);
            case "SPOUSE" -> linkSpouse(user, relative, req.getWeddingYear());
            case "CHILD" -> linkChild(user, relative);
            default -> throw new BadRequestException("Unsupported relation type: " + relationType);
        }

        return getPersonTree(personId);
    }

    /**
     * Depth-limited (max 6 hops) Bidirectional BFS using batched frontier queries.
     * Memory stays O(explored nodes), capped at MAX_EXPLORED_NODES (5,000), never loading full tables.
     */
    @Transactional(readOnly = true)
    public RelationPathResponse findRelationPath(Long fromId, Long toId) {
        if (fromId == null || toId == null) {
            throw new BadRequestException("fromId and toId must not be null");
        }
        Person fromPerson = personService.getActiveEntity(fromId);
        Person toPerson = personService.getActiveEntity(toId);

        if (fromId.equals(toId)) {
            return RelationPathResponse.builder()
                    .fromId(fromId)
                    .toId(toId)
                    .connected(true)
                    .hops(0)
                    .summary("Same person: " + fromPerson.getFullName())
                    .steps(Collections.emptyList())
                    .path(Collections.emptyList())
                    .build();
        }

        Map<Long, String> names = new HashMap<>();
        names.put(fromId, fromPerson.getFullName());
        names.put(toId, toPerson.getFullName());

        Map<Long, PathStep> forwardVisited = new HashMap<>();
        Map<Long, PathStep> backwardVisited = new HashMap<>();
        forwardVisited.put(fromId, null);
        backwardVisited.put(toId, null);

        Set<Long> forwardFrontier = new LinkedHashSet<>();
        Set<Long> backwardFrontier = new LinkedHashSet<>();
        forwardFrontier.add(fromId);
        backwardFrontier.add(toId);

        Long meetingNode = null;
        int hops = 0;

        while (!forwardFrontier.isEmpty() && !backwardFrontier.isEmpty() && hops < MAX_BFS_HOPS) {
            if (forwardVisited.size() + backwardVisited.size() >= MAX_EXPLORED_NODES) {
                break;
            }

            if (forwardFrontier.size() <= backwardFrontier.size()) {
                meetingNode = expandForward(forwardFrontier, forwardVisited, backwardVisited, names);
                if (meetingNode != null) {
                    break;
                }
            } else {
                meetingNode = expandBackward(backwardFrontier, backwardVisited, forwardVisited, names);
                if (meetingNode != null) {
                    break;
                }
            }
            hops++;
        }

        if (meetingNode == null) {
            return RelationPathResponse.builder()
                    .fromId(fromId)
                    .toId(toId)
                    .connected(false)
                    .hops(0)
                    .summary("No connection found within " + MAX_BFS_HOPS + " degrees of separation")
                    .steps(Collections.emptyList())
                    .path(Collections.emptyList())
                    .build();
        }

        List<RelationPathResponse.RelationStep> steps = reconstructPath(
                fromId, toId, meetingNode, forwardVisited, backwardVisited, names);
        List<String> pathText = steps.stream()
                .map(RelationPathResponse.RelationStep::getDescription)
                .toList();

        return RelationPathResponse.builder()
                .fromId(fromId)
                .toId(toId)
                .connected(true)
                .hops(steps.size())
                .summary(fromPerson.getFullName() + " to " + toPerson.getFullName() + " in " + steps.size() + " step(s)")
                .steps(steps)
                .path(pathText)
                .build();
    }

    private Long expandForward(
            Set<Long> frontier,
            Map<Long, PathStep> forwardVisited,
            Map<Long, PathStep> backwardVisited,
            Map<Long, String> names) {
        Map<Long, List<NeighborEdge>> adjacency = loadFrontierAdjacency(frontier, names);
        Set<Long> nextFrontier = new LinkedHashSet<>();

        for (Long u : frontier) {
            for (NeighborEdge edge : adjacency.getOrDefault(u, Collections.emptyList())) {
                Long v = edge.neighborId();
                if (!forwardVisited.containsKey(v)) {
                    forwardVisited.put(v, new PathStep(u, edge.forwardLabel()));
                    nextFrontier.add(v);
                    if (backwardVisited.containsKey(v)) {
                        frontier.clear();
                        frontier.addAll(nextFrontier);
                        return v;
                    }
                }
            }
        }
        frontier.clear();
        frontier.addAll(nextFrontier);
        return null;
    }

    private Long expandBackward(
            Set<Long> frontier,
            Map<Long, PathStep> backwardVisited,
            Map<Long, PathStep> forwardVisited,
            Map<Long, String> names) {
        Map<Long, List<NeighborEdge>> adjacency = loadFrontierAdjacency(frontier, names);
        Set<Long> nextFrontier = new LinkedHashSet<>();

        for (Long v : frontier) {
            for (NeighborEdge edge : adjacency.getOrDefault(v, Collections.emptyList())) {
                Long u = edge.neighborId();
                if (!backwardVisited.containsKey(u)) {
                    // Edge from u (closer to fromId) to v (closer to toId) uses reverseLabel
                    backwardVisited.put(u, new PathStep(v, edge.reverseLabel()));
                    nextFrontier.add(u);
                    if (forwardVisited.containsKey(u)) {
                        frontier.clear();
                        frontier.addAll(nextFrontier);
                        return u;
                    }
                }
            }
        }
        frontier.clear();
        frontier.addAll(nextFrontier);
        return null;
    }

    private Map<Long, List<NeighborEdge>> loadFrontierAdjacency(Set<Long> frontier, Map<Long, String> names) {
        if (frontier.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, List<NeighborEdge>> adj = new HashMap<>();

        List<PersonRepository.GraphPersonNode> nodes = personRepository.findGraphNodesByPersonIdIn(frontier);
        Set<Long> missingNameIds = new HashSet<>();
        Set<Long> siblingGroupIds = new HashSet<>();
        Set<Long> sharedParentIds = new HashSet<>();

        for (PersonRepository.GraphPersonNode node : nodes) {
            names.put(node.getPersonId(), node.getFullName());
            Long u = node.getPersonId();
            if (node.getFatherId() != null) {
                adj.computeIfAbsent(u, k -> new ArrayList<>()).add(new NeighborEdge(node.getFatherId(), "Father", "Child"));
                sharedParentIds.add(node.getFatherId());
                if (!names.containsKey(node.getFatherId())) missingNameIds.add(node.getFatherId());
            }
            if (node.getMotherId() != null) {
                adj.computeIfAbsent(u, k -> new ArrayList<>()).add(new NeighborEdge(node.getMotherId(), "Mother", "Child"));
                sharedParentIds.add(node.getMotherId());
                if (!names.containsKey(node.getMotherId())) missingNameIds.add(node.getMotherId());
            }
            if (node.getSiblingGroupId() != null) {
                siblingGroupIds.add(node.getSiblingGroupId());
            }
        }

        // Children of frontier nodes
        List<PersonRepository.GraphPersonNode> children = personRepository.findChildrenGraphNodes(frontier);
        for (PersonRepository.GraphPersonNode child : children) {
            names.put(child.getPersonId(), child.getFullName());
            if (child.getFatherId() != null && frontier.contains(child.getFatherId())) {
                adj.computeIfAbsent(child.getFatherId(), k -> new ArrayList<>())
                        .add(new NeighborEdge(child.getPersonId(), "Child", "Father"));
            }
            if (child.getMotherId() != null && frontier.contains(child.getMotherId())) {
                adj.computeIfAbsent(child.getMotherId(), k -> new ArrayList<>())
                        .add(new NeighborEdge(child.getPersonId(), "Child", "Mother"));
            }
        }

        // Siblings via shared parents
        if (!sharedParentIds.isEmpty()) {
            List<PersonRepository.GraphPersonNode> parentChildren = personRepository.findChildrenGraphNodes(sharedParentIds);
            for (PersonRepository.GraphPersonNode uNode : nodes) {
                for (PersonRepository.GraphPersonNode sib : parentChildren) {
                    if (!Objects.equals(uNode.getPersonId(), sib.getPersonId())
                            && ((uNode.getFatherId() != null && Objects.equals(uNode.getFatherId(), sib.getFatherId()))
                            || (uNode.getMotherId() != null && Objects.equals(uNode.getMotherId(), sib.getMotherId())))) {
                        names.put(sib.getPersonId(), sib.getFullName());
                        adj.computeIfAbsent(uNode.getPersonId(), k -> new ArrayList<>())
                                .add(new NeighborEdge(sib.getPersonId(), "Sibling", "Sibling"));
                    }
                }
            }
        }

        // Siblings via sibling_group_id (when parents are unknown)
        if (!siblingGroupIds.isEmpty()) {
            List<PersonRepository.GraphPersonNode> groupNodes = personRepository.findSiblingGroupNodes(siblingGroupIds);
            Map<Long, List<PersonRepository.GraphPersonNode>> byGroup = groupNodes.stream()
                    .collect(Collectors.groupingBy(PersonRepository.GraphPersonNode::getSiblingGroupId));
            for (PersonRepository.GraphPersonNode uNode : nodes) {
                if (uNode.getSiblingGroupId() != null) {
                    for (PersonRepository.GraphPersonNode sib : byGroup.getOrDefault(uNode.getSiblingGroupId(), Collections.emptyList())) {
                        if (!Objects.equals(uNode.getPersonId(), sib.getPersonId())) {
                            names.put(sib.getPersonId(), sib.getFullName());
                            adj.computeIfAbsent(uNode.getPersonId(), k -> new ArrayList<>())
                                    .add(new NeighborEdge(sib.getPersonId(), "Sibling", "Sibling"));
                        }
                    }
                }
            }
        }

        // Marriages
        List<MarriageRepository.MarriageEdgeProjection> marriages = marriageRepository.findEdgesForPersons(frontier);
        for (MarriageRepository.MarriageEdgeProjection m : marriages) {
            Long h = m.getHusbandId();
            Long w = m.getWifeId();
            if (h != null && w != null) {
                if (frontier.contains(h)) {
                    adj.computeIfAbsent(h, k -> new ArrayList<>()).add(new NeighborEdge(w, "Wife", "Husband"));
                    if (!names.containsKey(w)) missingNameIds.add(w);
                }
                if (frontier.contains(w)) {
                    adj.computeIfAbsent(w, k -> new ArrayList<>()).add(new NeighborEdge(h, "Husband", "Wife"));
                    if (!names.containsKey(h)) missingNameIds.add(h);
                }
            }
        }

        if (!missingNameIds.isEmpty()) {
            personRepository.findGraphNodesByPersonIdIn(missingNameIds)
                    .forEach(n -> names.put(n.getPersonId(), n.getFullName()));
        }

        return adj;
    }

    private List<RelationPathResponse.RelationStep> reconstructPath(
            Long fromId,
            Long toId,
            Long meetingNode,
            Map<Long, PathStep> forwardVisited,
            Map<Long, PathStep> backwardVisited,
            Map<Long, String> names) {
        List<RelationPathResponse.RelationStep> steps = new ArrayList<>();

        // Left half: fromId -> meetingNode
        List<RelationPathResponse.RelationStep> left = new ArrayList<>();
        Long curr = meetingNode;
        while (!curr.equals(fromId)) {
            PathStep step = forwardVisited.get(curr);
            Long prev = step.nextOrPrevId();
            String fromName = names.getOrDefault(prev, "Person#" + prev);
            String toName = names.getOrDefault(curr, "Person#" + curr);
            left.add(RelationPathResponse.RelationStep.builder()
                    .fromPersonId(prev)
                    .fromName(fromName)
                    .relation(step.relationLabel())
                    .toPersonId(curr)
                    .toName(toName)
                    .description(fromName + " --(" + step.relationLabel() + ")--> " + toName)
                    .build());
            curr = prev;
        }
        Collections.reverse(left);
        steps.addAll(left);

        // Right half: meetingNode -> toId
        curr = meetingNode;
        while (!curr.equals(toId)) {
            PathStep step = backwardVisited.get(curr);
            Long next = step.nextOrPrevId();
            String fromName = names.getOrDefault(curr, "Person#" + curr);
            String toName = names.getOrDefault(next, "Person#" + next);
            steps.add(RelationPathResponse.RelationStep.builder()
                    .fromPersonId(curr)
                    .fromName(fromName)
                    .relation(step.relationLabel())
                    .toPersonId(next)
                    .toName(toName)
                    .description(fromName + " --(" + step.relationLabel() + ")--> " + toName)
                    .build());
            curr = next;
        }

        return steps;
    }

    private void linkSiblings(Person user, Person relative) {
        if (Objects.equals(relative.getPersonId(), user.getPersonId())) {
            throw new BadRequestException("A person cannot be their own sibling");
        }

        Long targetFather = user.getFatherId() != null ? user.getFatherId() : relative.getFatherId();
        Long targetMother = user.getMotherId() != null ? user.getMotherId() : relative.getMotherId();

        if (targetFather != null || targetMother != null) {
            if (user.getFatherId() == null && targetFather != null) {
                personService.validateParentingAndAncestry(user.getPersonId(), targetFather, user.getMotherId());
                user.setFatherId(targetFather);
            }
            if (relative.getFatherId() == null && targetFather != null) {
                personService.validateParentingAndAncestry(relative.getPersonId(), targetFather, relative.getMotherId());
                relative.setFatherId(targetFather);
            }
            if (user.getMotherId() == null && targetMother != null) {
                personService.validateParentingAndAncestry(user.getPersonId(), user.getFatherId(), targetMother);
                user.setMotherId(targetMother);
            }
            if (relative.getMotherId() == null && targetMother != null) {
                personService.validateParentingAndAncestry(relative.getPersonId(), relative.getFatherId(), targetMother);
                relative.setMotherId(targetMother);
            }
        }

        // Always share sibling_group_id so siblings with unknown parents are never orphaned
        Long groupId = user.getSiblingGroupId() != null
                ? user.getSiblingGroupId()
                : (relative.getSiblingGroupId() != null ? relative.getSiblingGroupId() : user.getPersonId());
        user.setSiblingGroupId(groupId);
        relative.setSiblingGroupId(groupId);

        if (user.getHubId() != null && relative.getHubId() == null) {
            relative.setHubId(user.getHubId());
        } else if (user.getHubId() == null && relative.getHubId() != null) {
            user.setHubId(relative.getHubId());
        }

        personRepository.save(relative);
        personRepository.save(user);
    }

    private void linkSpouse(Person user, Person relative, Short weddingYear) {
        Long husbandId;
        Long wifeId;
        if ("FEMALE".equalsIgnoreCase(user.getGender()) || "MALE".equalsIgnoreCase(relative.getGender())) {
            husbandId = relative.getPersonId();
            wifeId = user.getPersonId();
        } else {
            husbandId = user.getPersonId();
            wifeId = relative.getPersonId();
        }

        if (marriageRepository.existsActiveMarriage(husbandId, wifeId, null)) {
            throw new BadRequestException("An active marriage already exists between these two persons");
        }

        marriageRepository.save(Marriage.builder()
                .husbandId(husbandId)
                .wifeId(wifeId)
                .weddingYear(weddingYear)
                .status("ACTIVE")
                .build());
    }

    private void linkChild(Person parent, Person child) {
        if ("FEMALE".equalsIgnoreCase(parent.getGender())) {
            personService.validateParentingAndAncestry(child.getPersonId(), child.getFatherId(), parent.getPersonId());
            child.setMotherId(parent.getPersonId());
        } else {
            personService.validateParentingAndAncestry(child.getPersonId(), parent.getPersonId(), child.getMotherId());
            child.setFatherId(parent.getPersonId());
        }
        if (parent.getHubId() != null && child.getHubId() == null) {
            child.setHubId(parent.getHubId());
        }
        personRepository.save(child);
    }

    private String resolveRelativeGender(String relType, String requestedGender, String userGender) {
        return switch (relType) {
            case "FATHER", "BROTHER" -> "MALE";
            case "MOTHER", "SISTER" -> "FEMALE";
            case "SPOUSE" -> {
                if (requestedGender != null && !requestedGender.isBlank()) {
                    yield requestedGender.toUpperCase().trim();
                }
                yield "MALE".equalsIgnoreCase(userGender) ? "FEMALE" : "MALE";
            }
            default -> (requestedGender != null && !requestedGender.isBlank())
                    ? requestedGender.toUpperCase().trim()
                    : "OTHER";
        };
    }

    private record PathStep(Long nextOrPrevId, String relationLabel) {
    }

    private record NeighborEdge(Long neighborId, String forwardLabel, String reverseLabel) {
    }
}
