package com.archipelago.core.jpa.mockdata;

import com.archipelago.core.mockdata.generator.StaticFaker;
import org.reflections.Reflections;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Just generates a snippet of enumeration code for the faker library */
public class GenerateEnum {

  public static void main(String[] args) {
    GenerateEnum inst = new GenerateEnum();
    inst.iterate();
  }

  public void iterate() {
    Reflections reflections = new Reflections("com.github.javafaker");
    Set<Class<?>> allClasses = reflections.getSubTypesOf(Object.class);
    Class[] ignore = {Object.class, String.class, Class.class};
    List<Class> ignoreList = Arrays.asList(ignore);

    for (Method m : StaticFaker.class.getMethods()) {
      for (Method m2 : m.getReturnType().getMethods()) {
        if (m2.getParameterCount() == 0 && !ignoreList.contains(m2.getDeclaringClass()))
          System.out.println(
              m.getName().toUpperCase(Locale.ROOT)
                  + "_"
                  + m2.getName().toUpperCase()
                  + "(()-> FakerInst."
                  + m.getName()
                  + "()."
                  + m2.getName()
                  + "()),");
      }
    }
  }
}
