package io.fluidsonic.graphql

private object NoOpVisitor : Visitor<Any?>() {

	override fun onNode(node: GNode, data: Any?, visit: Visit) = Unit
}

/**
 * Returns a visitor that does nothing for every node. The traversal still descends the whole tree, so this is the
 * neutral element wherever a visitor is required rather than a way to skip work.
 */
@InternalGraphqlApi
public fun <Data> Visitor.Companion.noOp(): Visitor<Data> = NoOpVisitor
