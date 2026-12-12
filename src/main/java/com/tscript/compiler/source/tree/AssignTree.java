package com.tscript.compiler.source.tree;

import com.tscript.compiler.source.utils.TreeVisitor;

/**
 * A tree node for an assignment or a compound assignment. For example:
 * <pre>
 *   <em>expression</em> = <em>expression</em>
 *   <em>expression</em> += <em>expression</em>
 * </pre>
 * The target of a compound assignment (and so the container and the key of {@code a[k] += v})
 * is evaluated once.
 *
 * @since 1.0
 * @author Lennart Köhler
 */
public interface AssignTree extends BinaryExpressionTree, NoPopOnStandaloneTree {

    /**
     * {@inheritDoc}
     */
    ExpressionTree getLeftOperand();

    /**
     * {@inheritDoc}
     */
    ExpressionTree getRightOperand();

    /**
     * Returns the operation of a compound assignment, e.g. {@link Operation#ADD} for
     * {@code x += 1}, or {@code null} for a plain assignment ({@code x = 1}).
     * @return the operation or {@code null}
     */
    Operation getOperationType();

    /**
     * @return whether this is a compound assignment like {@code x += 1}
     */
    default boolean isCompound() {
        return getOperationType() != null;
    }

    /**
     * {@inheritDoc}
     * @param visitor the visitor to be called
     * @param p a value to be passed to the visitor
     * @return {@inheritDoc}
     * @param <P> {@inheritDoc}
     * @param <R> {@inheritDoc}
     */
    @Override
    default <P, R> R accept(TreeVisitor<P, R> visitor, P p) {
        return visitor.visitAssign(this, p);
    }
}
