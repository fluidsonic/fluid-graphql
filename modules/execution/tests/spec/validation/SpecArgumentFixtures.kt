package testing

/**
 * §5.4's own type system: the Dog fragment target its counter-examples use, plus the `Arguments` type Example № 141
 * adds. Shared so that §5.4.2 and §5.4.3 can write their fixtures against the same schema the specification does.
 *
 * https://spec.graphql.org/draft/#sec-Validation.Examples
 */
internal const val DOG_SCHEMA = """
	|enum DogCommand { SIT DOWN HEEL }
	|type Dog {
	|   doesKnowCommand(dogCommand: DogCommand!): Boolean!
	|   isHouseTrained(atOtherHomes: Boolean): Boolean!
	|}
	|type Arguments {
	|   multipleRequirements(x: Int!, y: Int!): Int!
	|   booleanArgField(booleanArg: Boolean): Boolean
	|   floatArgField(floatArg: Float): Float
	|   intArgField(intArg: Int): Int
	|   nonNullBooleanArgField(nonNullBooleanArg: Boolean!): Boolean!
	|   booleanListArgField(booleanListArg: [Boolean]!): [Boolean]
	|   optionalNonNullBooleanArgField(optionalBooleanArg: Boolean! = false): Boolean!
	|}
	|type Query { dog: Dog arguments: Arguments }
"""
