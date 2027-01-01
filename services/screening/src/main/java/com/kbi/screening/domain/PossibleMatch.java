package com.kbi.screening.domain;

/**
 * One thing that was found. It names lists and scores, never a person.
 *
 * @param source where it comes from
 * @param list the list or record that matched
 * @param listVersion the version of that list
 * @param score how close the match is, from 0 to 1
 * @param topic the kind of entry, such as a sanction
 */
public record PossibleMatch(
    MatchSource source, String list, String listVersion, double score, String topic) {}
