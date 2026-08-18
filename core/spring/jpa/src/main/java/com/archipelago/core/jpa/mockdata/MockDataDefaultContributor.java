package com.archipelago.core.jpa.mockdata;



import com.archipelago.core.mockdata.generator.MockDataGenerator;

import java.util.Map;

/**
 * Implementers of this class in a spring context will add new default MockDataGenerators to the
 * service by Class
 */
public interface MockDataDefaultContributor {
  public void contribute(Map<Class, MockDataGenerator<?>> defaults);
}
