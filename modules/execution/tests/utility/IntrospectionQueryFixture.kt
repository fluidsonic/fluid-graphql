package testing

// The canonical introspection document, printed verbatim from graphql-js 17.0.2's `getIntrospectionQuery()` with
// default options — the document GraphiQL and every codegen tool sends. Regenerating it means printing it again,
// never editing it by hand.
internal const val introspectionQuery = """
	|
	|    query IntrospectionQuery {
	|      __schema {
	|        
	|        queryType { name kind }
	|        mutationType { name kind }
	|        subscriptionType { name kind }
	|        types {
	|          ...FullType
	|        }
	|        directives {
	|          name
	|          description
	|          
	|          
	|          
	|          locations
	|          args {
	|            ...InputValue
	|          }
	|        }
	|      }
	|    }
	|
	|    fragment FullType on __Type {
	|      kind
	|      name
	|      description
	|      
	|      
	|      fields(includeDeprecated: true) {
	|        name
	|        description
	|        args {
	|          ...InputValue
	|        }
	|        type {
	|          ...TypeRef
	|        }
	|        isDeprecated
	|        deprecationReason
	|      }
	|      inputFields {
	|        ...InputValue
	|      }
	|      interfaces {
	|        ...TypeRef
	|      }
	|      enumValues(includeDeprecated: true) {
	|        name
	|        description
	|        isDeprecated
	|        deprecationReason
	|      }
	|      possibleTypes {
	|        ...TypeRef
	|      }
	|    }
	|
	|    fragment InputValue on __InputValue {
	|      name
	|      description
	|      type { ...TypeRef }
	|      defaultValue
	|      
	|      
	|    }
	|
	|    fragment TypeRef on __Type {
	|      kind
	|      name
	|      ofType {
	|        name
	|        kind
	|        ofType {
	|          name
	|          kind
	|          ofType {
	|            name
	|            kind
	|            ofType {
	|              name
	|              kind
	|              ofType {
	|                name
	|                kind
	|                ofType {
	|                  name
	|                  kind
	|                  ofType {
	|                    name
	|                    kind
	|                    ofType {
	|                      name
	|                      kind
	|                      ofType {
	|                        name
	|                        kind
	|                      }
	|                    }
	|                  }
	|                }
	|              }
	|            }
	|          }
	|        }
	|      }
	|    }
	|  
"""
