package com.archipelago.core.mockdata.generator;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

@Documented
@Retention(value = RUNTIME)
@Target(value = ElementType.FIELD)
public @interface MockData {

  /**
   * Defines the mock data generator for the field
   *
   * @return
   */
  MockDataEnum value() default MockDataEnum.ENTITY;

  /**
   * Defines the scope of the mock value
   *
   * @return
   */
  MockScope scope() default MockScope.PROTOTYPE;

  /**
   * if true, the production data anonymizer will overwrite the field with a mock value
   *
   * @return
   */
  boolean anon() default false;
}
