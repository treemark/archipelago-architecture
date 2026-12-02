package com.archipelago.core.pulumi;

import com.pulumi.Context;

import java.util.function.Consumer;

/**
 * The stack program's contract: a Pulumi program that receives its build facts
 * from Gradle instead of re-deriving them.
 *
 * <p>{@code archipelago.pulumi-stack} instantiates the implementing class
 * in-process, calls {@link #setBean(PulumiGradleBean)} once, then
 * {@link #accept(Context)} with the Pulumi context. Implementations live in
 * {@code <island>/pulumi} modules and are named by {@code pulumi.className}.
 *
 * <p>The plugin links to this interface and to {@link PulumiGradleBean}
 * <em>by name</em> (a reflective bridge, see the iac plan D31), so the shape
 * below is a contract: keep changes additive.
 */
public interface PulumiProject extends Consumer<Context> {

    /** Injected before {@link #accept(Context)} runs. Never null. */
    void setBean(PulumiGradleBean bean);
}
