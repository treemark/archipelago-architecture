package com.archipelago.core.jpa.mockdata;

import com.archipelago.core.mockdata.generator.MockDataEnum;
import com.archipelago.core.mockdata.generator.MockDataGenerator;
import com.archipelago.core.mockdata.generator.MockScope;
import com.archipelago.core.mockdata.generator.StaticFaker;
import com.github.javafaker.Faker;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationListener;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.stereotype.Service;

import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.InaccessibleObjectException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

/**
 * Generates mock object graphs of JPA entities. @See
 * https://docs.google.com/document/d/1CoJGsWPd8DXwapZTEU99dd-ekvdh__HLMl8OagyLFb0/edit# for
 * documentation
 */
@Service
public class MockDataService implements ApplicationListener<ContextRefreshedEvent> {

    Logger logger = LoggerFactory.getLogger(this.getClass());

    Map<Class, MockDataGenerator<?>> defaults;

    /**
     * Defines initial class level defaults for MockGenerator
     */
    @PostConstruct
    private void initTypeMap() {
        Faker faker = Faker.instance();
        defaults = new HashMap<Class, MockDataGenerator<?>>();
        defaults.put(String.class, () -> StaticFaker.numerify("MOCK_VALUE-#####"));
        defaults.put(Date.class, () -> new Date());
        defaults.put(LocalDate.class, () -> LocalDate.now());
        defaults.put(Integer.class, () -> RandomUtil.rand(0, 10));
        defaults.put(
                UUID.class, () -> UUID.randomUUID());
    }

    /**
     * Maintains state of class level and field level singletons
     */
    private static class MockContext {
        Stack<Object> instanceStack = new Stack<>();
        Stack<Field> fieldStack = new Stack<>();

        Set<Class> visited = new HashSet<Class>();
        Map<Field, Object> visitedFields = new HashMap<>();

        Map<Class, Object> classSingleton = new HashMap<Class, Object>();
        Map<Field, Object> fieldSingleton = new HashMap<Field, Object>();
        // Map<Field, MockDataGenerator> prototypes = new HashMap<Field, MockDataGenerator>();

        public void clear() {
            visited.clear();
            classSingleton.clear();
            fieldSingleton.clear();
            visitedFields.clear();
        }
    }

    /**
     * Singleton scopes override prototyoe and field scopes, so we have to pre-scan the object graph
     * for these before doing any work.
     *
     * @param cls
     */
    private void prescanForSingleton(Class cls) {
        MockContext ctx = this.ctxLocal.get();
        if (ctx.visited.add(cls)) // Avoid processing cyclic references
            for (Field f : cls.getDeclaredFields()) {
                GeneratorDuck generator = findGenerator(f);
                Class<?> fieldCls = (!f.getType().isArray()) ? f.getType() : f.getType().getComponentType();
                if (generator != null) {
                    switch (generator.scope) {
                        case SINGLETON:
                            ctx.classSingleton.computeIfAbsent(fieldCls, (key) -> generator.mock.generate());
                            break;
                        case FIELD:
                            // nothing
                            break;
                        case PROTOTYPE:
                            // nothing
                            break;
                    }
                    prescanForSingleton(fieldCls);
                }
            }
    }

    ThreadLocal<MockContext> ctxLocal = new ThreadLocal<>();

    /**
     * Registers the given object as a singleton in the present mock context. All requested mocks of
     * the object's class will be assigned this instance for the life of the context
     *
     * @param singleton
     */
    public <T> T registerSingleton(T singleton) {
        assertContext();
        MockContext ctx = this.ctxLocal.get();
        ctx.classSingleton.put(singleton.getClass(), singleton);
        return singleton;
    }

    /**
     * Executes the provided Callable, initializing the MockContext for scope
     *
     * @param action The mock logic
     * @param <T>
     * @return The results of the action
     */
    public <T> T mock(Callable<T> action) {
        if (ctxLocal.get() != null) {
            throw new MockException("A MockContext already exists, did you nest calls to mock()?");
        }
        try {
            // initialize the context
            ctxLocal.set(new MockContext());
            return action.call();
        } catch (Exception e) {
            throw new MockException("Unexpected exception during mock", e);
        } finally {
            // clear the context
            ctxLocal.remove();
        }
    }

    /**
     * Called from within a invocation of mock(), creates an instance of the provided class and passes
     * it to populate
     *
     * @param cls
     * @param <T>
     * @return
     */
    public <T> T create(Class<T> cls) {
        try {
            ctxLocal.get().visitedFields.clear();
            return createInternal(cls);
        } finally {
            ctxLocal.get().visitedFields.clear();
        }
    }

    private <T> T createInternal(Class<T> cls) {
        try {
            if (cls.isInterface()) return null;
            if (cls.isEnum()) return cls.getEnumConstants()[0];
            T inst = cls.getConstructor().newInstance();
            return populateInternal(inst);
        } catch (InstantiationException
                | IllegalAccessException
                | InvocationTargetException
                | NoSuchMethodException e) {
            throw new MockException("Could not instantiate mock class", e);
        }
    }

    /**
     * Uses reflection to inspect all fields of the provided instance, looking for @MockData
     * annotations. All null fields will be populated using the MockDataGenerator on the @MockData
     * annotation, or a default if none are found. Entity will be recursively traversed.
     * Any @PostConstruct annotated methods will be invoked
     *
     * @param inst
     * @param <T>
     * @return
     */
    public <T> T populate(T inst) {
        try {
            ctxLocal.get().visitedFields.clear();
            return populateInternal(inst);
        } finally {
            ctxLocal.get().visitedFields.clear();
        }
    }

    @SneakyThrows
    private <T> T populateInternal(T inst) {
        assertContext();
        prescanForSingleton(inst.getClass());
        Stack<Object> stack = ctxLocal.get().instanceStack;
        Stack<Field> fieldStack = ctxLocal.get().fieldStack;
        try {
            stack.push(inst);
            Class<?> cls = inst.getClass();
            for (Field f : cls.getDeclaredFields()) {
                try {
                    ctxLocal.get().fieldStack.push(f);

                    if (f.getAnnotation(Id.class) == null) {
                        //check for recusion
                        for (int i = fieldStack.size() - 2; i >= 0; i--) {
                            Field fieldAbove = fieldStack.get(i);
                            if (fieldAbove.equals(f)) {
                                //then we are in a recursive loop.
                                //String fieldStackStr = fieldStack.stream().map((r) -> r.toString()).collect(Collectors.joining("\n"));
                                //logger.warn("Recursion! {}", fieldStackStr);
                                return (T) stack.get(i);
                            }
                        }

                        f.setAccessible(true);
                        GeneratorDuck generator = findGenerator(f);

                        if (f.get(inst) == null) { // If it's a null value field
                            // and we found a generator
                            if (generator != null) {
                                Object value = handleScope(generator, f);
                                if (f.getType() == String.class) {
                                    value = value.toString();
                                    Column colAnno = f.getAnnotation(Column.class);
                                    if (colAnno != null) {
                                        if (colAnno.length() > 4)
                                            value = StringUtils.abbreviate(value.toString(), colAnno.length());
                                        else
                                            value = StringUtils.truncate(value.toString(), colAnno.length());
                                    }
                                }

                                f.set(inst, value);
                            }
                        }
                    }
                } catch (Exception e) {
                    throw e;
                } finally {
                    fieldStack.pop();
                }
            }
            invokePostConstruct(inst);
            return inst;
        } catch (MockException e) {
            throw e;
        } catch (Exception e) {
            throw new MockException(e);
        } finally {
            stack.pop();
        }
    }

    private void assertContext() {
        if (ctxLocal.get() == null)
            throw new MockException(
                    "You must use the mock(Callable<T>) method to establish a context before calling this method");
    }

    /**
     * Returns the mock value for the field based on the scope of the GeneratorDuck
     *
     * @param generator
     * @param f
     * @return
     */
    private Object handleScope(GeneratorDuck generator, Field f) {
        Class<?> fieldCls = (!f.getType().isArray()) ? f.getType() : f.getType().getComponentType();

        // Singletons override other level annotations, discovered in prescan.
        Object singleton = (this.ctxLocal.get().classSingleton.get(fieldCls));
        if (singleton != null) return singleton;

        // Else do what the generator duck says
        switch (generator.scope) {
            case PROTOTYPE:
                return generator.mock.generate();
            case FIELD:
                return ctxLocal.get().fieldSingleton.computeIfAbsent(f, (key) -> generator.mock.generate());
            case SINGLETON:
                Class<?> cls = (!f.getType().isArray()) ? f.getType() : f.getType().getComponentType();
                return ctxLocal
                        .get()
                        .classSingleton
                        .computeIfAbsent(cls, (key) -> generator.mock.generate());
        }
        throw new MockException("Scope not recognized" + generator.scope);
    }

    /**
     * Look for and invoke any @PostConstruct methods in the object
     *
     * @param inst
     * @param <T>
     */
    private <T> void invokePostConstruct(T inst) {
        for (Method m : inst.getClass().getMethods()) {
            PostConstruct anno = m.getAnnotation(PostConstruct.class);
            if (anno != null && m.getParameterCount() == 0) {
                try {
                    m.invoke(inst);
                } catch (Exception e) {
                    throw new MockException(
                            "Failed to invoke post construct on class: " + inst.getClass(), e);
                }
            }
        }
    }

    /**
     * Duck Typed representation of a MockData annotation (Annotations can't implement interfaces)
     */
    private class GeneratorDuck {
        MockDataGenerator mock;
        MockScope scope = MockScope.PROTOTYPE;
    }

    /**
     * Look for an annotation who's properties match the GeneratorDuck, (Annotations can't implement
     * interfaces)
     *
     * @param f The field to be inspected
     * @return The Duck
     */
    private GeneratorDuck findGenerator(Field f) {
        GeneratorDuck duck = null;
        // Find duck typed annotations
        for (Annotation anno : f.getAnnotations()) {
            try {
                f.setAccessible(true);
                Method valueMethod = anno.getClass().getDeclaredMethod("value", null);
                Class<?> returnType = valueMethod.getReturnType();

                if (MockDataGenerator.class.isAssignableFrom(returnType)) {
                    MockDataGenerator gen = (MockDataGenerator) valueMethod.invoke(anno);
                    MockScope scope = MockScope.PROTOTYPE; // Default
                    Method scopeMethod = anno.getClass().getDeclaredMethod("scope", null);
                    duck = new GeneratorDuck();
                    duck.mock = gen;

                    if (scopeMethod != null
                            && MockScope.class.isAssignableFrom(scopeMethod.getReturnType())) {
                        duck.scope = (MockScope) scopeMethod.invoke(anno);
                    }

                    if (duck.mock == MockDataEnum.ENTITY) {
                        Class<?> cls = (!f.getType().isArray()) ? f.getType() : f.getType().getComponentType();
                        duck.mock = () -> this.create(cls);
                    }
                    return duck;
                }
            } catch (NoSuchMethodException e) {
            } catch (InaccessibleObjectException e) {
            } catch (Exception e) {
                logger.error("Failed to process annotation " + anno, e);
            }
        }
        // use defaults if not found.
        Class<?> cls = (!f.getType().isArray()) ? f.getType() : f.getType().getComponentType();

        MockDataGenerator<?> def = defaults.get(f.getType());
        if (cls.getAnnotation(Entity.class) != null) {
            // then we're an entity, recurse.
            duck = new GeneratorDuck();
            // Class<?> cls = (!f.getType().isArray()) ? f.getType() : f.getType().getComponentType();
            duck.mock = () -> this.createInternal(cls);
            return duck;
        } else if (def != null) {
            duck = new GeneratorDuck();
            duck.mock = def;
            return duck;
        } else {
            duck = new GeneratorDuck();
            duck.mock = getGenericGenerator(f.getType());
            return (duck.mock != null) ? duck : null;
        }
    }

    public <T> MockDataGenerator<T> getGenericGenerator(Class<T> cls) {
        if (cls.isAssignableFrom(String.class))
            return () -> (T) StaticFaker.letterify("?????");
        else if (cls.isEnum())
            return () -> (T) cls.getEnumConstants()[0];
        else if (cls.isAssignableFrom(Number.class))
            return () -> (T) Integer.decode("0");
        else
            return null;
    }

    /***
     * Look for implementations of MockDataDefaultContributor if the context is refreshed and add them to the default map
     * @param event
     */

    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        for (MockDataDefaultContributor contributor :
                event.getApplicationContext().getBeansOfType(MockDataDefaultContributor.class).values()) {
            contributor.contribute(defaults);
        }
    }
}
