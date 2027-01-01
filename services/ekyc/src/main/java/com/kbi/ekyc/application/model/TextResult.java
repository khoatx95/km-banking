package com.kbi.ekyc.application.model;

import com.kbi.ekyc.domain.CardText;

/** What the vendor read from the card, and the model that read it. */
public record TextResult(CardText text, String modelVersion) {}
