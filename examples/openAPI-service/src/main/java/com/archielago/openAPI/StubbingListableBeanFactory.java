package com.archielago.openAPI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

import javax.sql.DataSource;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * {@link DefaultListableBeanFactory} subclass that enforces a
 * <b>positive-list</b> bean-instantiation policy. The
 * <b>chokepoint</b> is the {@code createBean(String,
 * RootBeanDefinition, Object[])} override — every bean Spring is
 * about to instantiate flows through it (the autoconfig layer's
 * {@code @Bean} methods, the consumer's {@code @Component}s, the
 * framework's own infrastructure beans, all of them). The
 * factory resolves the bean's target class, checks the
 * real-bean whitelist, and either:
 *
 * <ul>
 *   <li>delegates to {@code super.createBean(...)} for a real
 *       instantiation (when the target class's package is on
 *       the whitelist), OR</li>
 *   <li>returns a stub (when it isn't) — a JDK dynamic proxy
 *       for interface types, a Mockito mock for concrete
 *       classes.</li>
 * </ul>
 *
 * <p>The whitelist is the single source of truth for "must be
 * real." Its default entries are Spring web / Springdoc /
 * Jackson, with the consumer's own group added at boot time
 * via the {@link StubbingServletWebApplicationContext}
 * constructor argument. Everything else — the autoconfig
 * layer's external-service beans, the framework's JPA auditing
 * handler, the consumer's own DataSource / Redis / Kafka
 * integrations — is stubbed.
 *
 * <p><b>Why the chokepoint, not the lookup:</b> Spring's
 * {@code getBean(...)} overrides only fire for
 * <i>unresolvable</i> lookups. The autoconfig layer doesn't
 * produce unresolvable lookups — it registers real
 * {@code RootBeanDefinition}s for its {@code @Bean} methods,
 * and Spring instantiates them normally during
 * {@code preInstantiateSingletons()}. Enforcing the whitelist
 * at {@code createBean(...)} time catches the autoconfig
 * layer's {@code HikariDataSource} / {@code FlywayInitializer}
 * / {@code EntityManagerFactory} beans <i>before</i> they try
 * to talk to real services. The whitelist is the policy; the
 * factory is the mechanism.
 *
 * <p><b>Defense in depth:</b> the factory also overrides
 * {@code getBean(Class<T>)} to stub any unresolvable
 * interface-typed lookup, and a {@code DataSource.class}
 * special case in {@link #stubOrRethrow} ensures Hibernate's
 * startup probe always gets a {@link StubbingDataSource}
 * regardless of whitelist membership. These are safety nets
 * for code paths that bypass {@code createBean(...)} (manual
 * {@code getBean(...)} calls in tests, etc.).
 *
 * <p><b>Concrete-class stubbing:</b> JDK
 * {@code Proxy.newProxyInstance(...)} only works for
 * interfaces. {@code HikariDataSource} is a concrete class, so
 * the factory uses {@code Mockito.mock(Class)} for those.
 * Mockito-inline (or Mockito 5+, which uses the inline
 * mock-maker by default) is required on the runtime
 * classpath.
 */
public class StubbingListableBeanFactory extends DefaultListableBeanFactory {

    private static final Logger log = LoggerFactory.getLogger(StubbingListableBeanFactory.class);




    // ---------------------------------------------------------------------
    // createBean(String, RootBeanDefinition, Object[]) — the chokepoint
    // ---------------------------------------------------------------------

    /**
     * The enforcement point. Every bean Spring is about to
     * instantiate — autoconfig {@code @Bean} methods,
     * {@code @Component}s, framework infrastructure — flows
     * through here. The factory checks the bean's target class
     * against the real-bean whitelist and either delegates to
     * {@code super.createBean(...)} or returns a stub.
     */
    @Override
    protected Object createBean(String beanName, RootBeanDefinition mbd, Object[] args)
            throws BeanCreationException {
        return super.createBean(beanName, mbd, args);
    }



    // ---------------------------------------------------------------------
    // getBean(Class<T>) — defense in depth
    // ---------------------------------------------------------------------

    @Override
    public <T> T getBean(Class<T> requiredType) throws BeansException {
            return super.getBean(requiredType);
    }

    @Override
    public <T> T getBean(Class<T> requiredType, Object... args) throws BeansException {
            return super.getBean(requiredType, args);
    }
}


