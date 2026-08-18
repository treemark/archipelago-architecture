package com.archipelago.core.mockdata.generator;

@FunctionalInterface
public interface MockDataGenerator<T> {
  T generate();
}
