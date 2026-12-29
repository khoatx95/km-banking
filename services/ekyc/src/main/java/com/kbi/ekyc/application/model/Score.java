package com.kbi.ekyc.application.model;

/** A score of the vendor, from 0 to 1, and the model that gave it. */
public record Score(double value, String modelVersion) {}
