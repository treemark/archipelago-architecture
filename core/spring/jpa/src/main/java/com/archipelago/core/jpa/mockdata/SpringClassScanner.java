package com.archipelago.core.jpa.mockdata;

import jakarta.persistence.Entity;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;


public class SpringClassScanner {

  //  public static void main(String[] args) throws Exception {
  //    System.out.println("Finding annotated classes using Spring:");
  //    new SpringClassScanner().findAnnotatedClasses("com.blumeglobal");
  //  }

  public void findAnnotatedClasses(String scanPackage) {
    ClassPathScanningCandidateComponentProvider provider = createComponentScanner();
    for (BeanDefinition beanDef : provider.findCandidateComponents(scanPackage)) {
      printMetadata(beanDef);
    }
  }

  private ClassPathScanningCandidateComponentProvider createComponentScanner() {
    // Don't pull default filters (@Component, etc.):
    ClassPathScanningCandidateComponentProvider provider =
        new ClassPathScanningCandidateComponentProvider(false);
    provider.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
    return provider;
  }

  private void printMetadata(BeanDefinition beanDef) {
    try {
      Class<?> cl = Class.forName(beanDef.getBeanClassName());
      Entity findable = cl.getAnnotation(Entity.class);
      System.out.printf(
          "Found class: %s, with meta name: %s%n", cl.getSimpleName(), findable.name());
    } catch (Exception e) {
      System.err.println("Got exception: " + e.getMessage());
    }
  }
}
