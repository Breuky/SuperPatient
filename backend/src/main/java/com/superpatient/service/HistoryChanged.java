package com.superpatient.service;

import java.util.Set;

/** 同一事务中重算受本次写入影响的指标，包括被移除的指标。 */
public record HistoryChanged(Long userId, Set<Integer> ids) {}
