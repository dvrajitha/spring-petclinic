/*
 * Copyright 2012-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.samples.petclinic.search;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import jakarta.persistence.criteria.AbstractQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.From;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.samples.petclinic.owner.Owner;
import org.springframework.samples.petclinic.owner.Pet;
import org.springframework.samples.petclinic.owner.PetType;
import org.springframework.samples.petclinic.owner.Visit;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Finds owners that match a {@link PetSearchCriteria}, and which of their pets matched.
 * <p>
 * Each page takes two queries. The first selects owners: owner filters apply directly,
 * and all pet and visit filters sit in one {@code EXISTS} subquery, so every owner
 * appears once and paging is plain. The second finds which pets of the owners on that
 * page matched. Both use {@link #petPredicates}, so "which owners match" and "which pets
 * are highlighted" cannot disagree.
 */
@Repository
public class OwnerSearchRepository {

	private static final char LIKE_ESCAPE = '\\';

	private final EntityManager em;

	public OwnerSearchRepository(EntityManager em) {
		this.em = em;
	}

	@Transactional(readOnly = true)
	public Page<OwnerSearchResult> search(PetSearchCriteria criteria, Pageable pageable) {
		CriteriaBuilder cb = em.getCriteriaBuilder();

		CriteriaQuery<Owner> query = cb.createQuery(Owner.class);
		Root<Owner> owner = query.from(Owner.class);
		query.select(owner)
			.where(ownerPredicates(cb, query, owner, criteria))
			.orderBy(cb.asc(owner.get("lastName")), cb.asc(owner.get("firstName")), cb.asc(owner.get("id")));
		List<Owner> owners = em.createQuery(query)
			.setFirstResult((int) pageable.getOffset())
			.setMaxResults(pageable.getPageSize())
			.getResultList();

		CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
		Root<Owner> countOwner = countQuery.from(Owner.class);
		countQuery.select(cb.count(countOwner)).where(ownerPredicates(cb, countQuery, countOwner, criteria));
		long total = em.createQuery(countQuery).getSingleResult();

		Map<Integer, Set<Integer>> matchedPetIds = matchedPetIds(cb, owners, criteria);
		List<OwnerSearchResult> results = owners.stream().map(o -> {
			Set<Integer> petIds = matchedPetIds.getOrDefault(o.getId(), Set.of());
			return new OwnerSearchResult(o, o.getPets().stream().filter(p -> petIds.contains(p.getId())).toList());
		}).toList();
		return new PageImpl<>(results, pageable, total);
	}

	private Predicate[] ownerPredicates(CriteriaBuilder cb, AbstractQuery<?> query, Root<Owner> owner,
			PetSearchCriteria criteria) {
		List<Predicate> predicates = new ArrayList<>();
		if (criteria.ownerName() != null) {
			String prefix = escapeLike(lower(criteria.ownerName())) + "%";
			predicates.add(cb.or(cb.like(cb.lower(owner.get("firstName")), prefix, LIKE_ESCAPE),
					cb.like(cb.lower(owner.get("lastName")), prefix, LIKE_ESCAPE)));
		}
		if (criteria.ownerCity() != null) {
			predicates.add(cb.equal(cb.lower(owner.get("city")), lower(criteria.ownerCity())));
		}
		if (criteria.hasPetFilters()) {
			Subquery<Integer> petExists = query.subquery(Integer.class);
			Root<Owner> subOwner = petExists.from(Owner.class);
			Join<Owner, Pet> pet = subOwner.join("pets");
			List<Predicate> subPredicates = new ArrayList<>();
			subPredicates.add(cb.equal(subOwner.get("id"), owner.get("id")));
			subPredicates.addAll(petPredicates(cb, petExists, pet, criteria));
			petExists.select(subOwner.get("id")).where(subPredicates.toArray(Predicate[]::new));
			predicates.add(cb.exists(petExists));
		}
		return predicates.toArray(Predicate[]::new);
	}

	/**
	 * Conditions on one pet. Visit conditions go in a nested {@code EXISTS}, so they all
	 * hold for the same visit of that pet.
	 */
	private List<Predicate> petPredicates(CriteriaBuilder cb, AbstractQuery<?> query, From<?, Pet> pet,
			PetSearchCriteria criteria) {
		List<Predicate> predicates = new ArrayList<>();
		if (criteria.petName() != null) {
			predicates.add(cb.equal(cb.lower(pet.get("name")), lower(criteria.petName())));
		}
		if (criteria.petType() != null) {
			Join<Pet, PetType> type = pet.join("type");
			predicates.add(cb.equal(cb.lower(type.get("name")), lower(criteria.petType())));
		}
		if (criteria.bornFrom() != null) {
			predicates.add(cb.greaterThanOrEqualTo(pet.get("birthDate"), criteria.bornFrom()));
		}
		if (criteria.bornTo() != null) {
			predicates.add(cb.lessThanOrEqualTo(pet.get("birthDate"), criteria.bornTo()));
		}
		if (criteria.hasVisitFilters()) {
			Subquery<Integer> visitExists = query.subquery(Integer.class);
			Root<Pet> visitPet = visitExists.from(Pet.class);
			Join<Pet, Visit> visit = visitPet.join("visits");
			List<Predicate> visitPredicates = new ArrayList<>();
			visitPredicates.add(cb.equal(visitPet.get("id"), pet.get("id")));
			if (criteria.visitedFrom() != null) {
				visitPredicates.add(cb.greaterThanOrEqualTo(visit.get("date"), criteria.visitedFrom()));
			}
			if (criteria.visitedTo() != null) {
				visitPredicates.add(cb.lessThanOrEqualTo(visit.get("date"), criteria.visitedTo()));
			}
			if (criteria.visitKeyword() != null) {
				Expression<String> description = cb.lower(visit.get("description"));
				visitPredicates
					.add(cb.like(description, "%" + escapeLike(lower(criteria.visitKeyword())) + "%", LIKE_ESCAPE));
			}
			visitExists.select(visitPet.get("id")).where(visitPredicates.toArray(Predicate[]::new));
			predicates.add(cb.exists(visitExists));
		}
		return predicates;
	}

	private Map<Integer, Set<Integer>> matchedPetIds(CriteriaBuilder cb, List<Owner> owners,
			PetSearchCriteria criteria) {
		Map<Integer, Set<Integer>> matched = new HashMap<>();
		if (owners.isEmpty() || !criteria.hasPetFilters()) {
			return matched;
		}
		CriteriaQuery<Tuple> query = cb.createTupleQuery();
		Root<Owner> owner = query.from(Owner.class);
		Join<Owner, Pet> pet = owner.join("pets");
		List<Predicate> predicates = new ArrayList<>();
		predicates.add(owner.get("id").in(owners.stream().map(Owner::getId).toList()));
		predicates.addAll(petPredicates(cb, query, pet, criteria));
		query.multiselect(owner.get("id"), pet.get("id")).where(predicates.toArray(Predicate[]::new));
		for (Tuple row : em.createQuery(query).getResultList()) {
			matched.computeIfAbsent(row.get(0, Integer.class), id -> new HashSet<>()).add(row.get(1, Integer.class));
		}
		return matched;
	}

	private static String lower(String value) {
		return value.toLowerCase(Locale.ROOT);
	}

	private static String escapeLike(String value) {
		return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
	}

}
