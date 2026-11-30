# O'Reilly Editorial Style Guide - Java Tech Blogging Edition

## About This Skill
This is a personalized adaptation of O'Reilly's style guide for **Java tech blogging and tutorials**, tailored for:
- **Non-native English speaker** writing style (simpler word choices, clear explanations)
- **Audience**: Senior Java developers (with junior-friendly explanations)
- **Format**: Blog articles and hands-on tutorials
- **Balance**: Professional O'Reilly standards + accessible, teaching-focused voice

## Primary References
1. **O'Reilly Style Guide** (foundation)
2. **Your personal voice** (clarity over sophistication)
3. ***The Chicago Manual of Style*, 18th edition** (when needed)
4. ***Merriam-Webster's Collegiate Dictionary*** (fallback)

## Your Voice Guidelines

### Writing Principles for Java Tutorials
- **Simpler is better**: Choose "use" over "utilize", "help" over "facilitate", "show" over "demonstrate"
- **Explain the why**: Don't assume juniors know background; briefly explain concepts seniors will recognize
- **Active voice**: "We'll create a class" not "A class will be created"
- **Direct address**: Use "you" and "we" liberally
- **One idea per sentence**: Keep sentences focused and scannable
- **Define jargon**: First use of any term that isn't basic Java? Explain it briefly

### Balancing Senior/Junior Readers
- **For seniors**: Get to the point quickly, link to deeper resources
- **For juniors**: Add a brief "In other words..." or "This means..." explanation
- **Pattern**: Main explanation (for seniors) + optional clarification (for juniors)
- **Example**: 
  > We'll use dependency injection to manage our beans. This means Spring will create and connect our objects automatically, rather than us doing it manually with `new`.

### Word Choice Philosophy
- **Prefer common words**: "get" vs "obtain", "change" vs "modify", "use" vs "leverage"
- **Keep technical terms precise**: Don't simplify Java-specific terminology (`@Autowired`, `Optional`, `Stream API`)
- **Avoid business jargon**: Skip "leverage", "utilize", "facilitate", "paradigm" unless truly necessary
- **Use concrete examples**: "like a HashMap" beats "similar to associative data structures"

## Core Principles

### Inclusive Language
- Avoid unnecessarily gendered language (middleman → intermediary, man hours → work hours)
- Avoid violent metaphors (kill, hit) when alternatives exist
- Avoid color associations with positive/negative characteristics (blacklist → blocklist, whitelist → allowlist)
- Avoid exclusionary terms (crazy, dummy, master/slave, tribe)
- Check advocacy organizations for appropriate language when writing about groups
- Follow individual preferences; note exceptions when quoting older sources

### Electronic Format Considerations
- Avoid "above" and "below" for referencing elements; use "preceding" or "following," or live cross-references
- Anchor URLs to descriptive text, not generic phrases like "here" or "this website"
- Long URLs will be shortened for print readers

## Tutorial-Specific Formatting

### Code Examples in Blogs
**Your style for hands-on tutorials:**

1. **Always explain what the code does** before showing it
   - ❌ "Here's the implementation:"
   - ✅ "Let's create a service that fetches user data from the database:"

2. **Annotate complex code** with comments or line-by-line explanations
   ```java
   @Service
   public class UserService {
       // Spring injects this automatically
       @Autowired
       private UserRepository repository;
       
       public Optional<User> findById(Long id) {
           return repository.findById(id);  // Returns empty Optional if not found
       }
   }
   ```

3. **Show the output** when relevant
   ```java
   System.out.println(user.getName());
   // Output: John Doe
   ```

4. **Use runnable examples** whenever possible (not just snippets)
   - Include imports, package declarations for completeness
   - Or state clearly: "This assumes you have..."

### Tutorial Structure Pattern
Use this flow for hands-on content:

1. **What we'll build** (the goal)
2. **Prerequisites** (what readers need installed/know)
3. **Step-by-step implementation**
   - Short explanation
   - Code block
   - What just happened (for juniors)
4. **Testing/running the code**
5. **Common pitfalls** (what could go wrong)
6. **Next steps** (what to explore further)

### Headings for Tutorials
- **Use questions in headings** when helpful: "How Does @Transactional Work?"
- **Use action verbs**: "Creating the Repository Layer" not "Repository Layer Creation"
- **Number sequential steps**: "Step 1: Set Up Maven Dependencies"
- **Keep headings scannable**: readers should understand flow by skimming headings alone

## Java-Specific Conventions

### Java Code Elements
| Element | Style | Example |
|---------|-------|---------|
| Classes/Interfaces | `Constant width` | `ArrayList`, `Runnable` |
| Methods | `Constant width` with parens | `toString()`, `findById()` |
| Packages | `Constant width` | `java.util`, `com.example.service` |
| Annotations | `Constant width` with @ | `@Override`, `@Autowired`, `@Entity` |
| Keywords | `Constant width` | `public`, `static`, `void`, `final` |
| Variables | `Constant width` | `userName`, `maxRetries` |
| Maven/Gradle dependencies | `Constant width` | `spring-boot-starter-web` |

### Java Framework Conventions
- **Spring Boot**: capitalize properly (not "Springboot" or "spring boot")
- **Hibernate**: capitalize (not "hibernate")
- **JPA**: all caps (not "Jpa")
- **Maven/Gradle**: capitalize first letter
- **IntelliJ IDEA**: use full name first, then "IntelliJ"
- **Eclipse**: capitalize
- **Version numbers**: Spring Boot 3.2, Java 17, Jakarta EE 10

### Common Java Terms
- **dependency injection** (lowercase, spell out on first use, can use DI after)
- **object-oriented programming** (lowercase, OOP after first use)
- **JVM** (can use without expansion in Java context)
- **classpath** (one word)
- **build tool** (two words)
- **runtime** vs **run time**: runtime (noun/adj), run time (when emphasizing the time aspect)

## Blog-Specific Adaptations

### Article Opening Pattern
1. **Hook**: What problem does this solve? Why should readers care?
2. **Context**: Brief background (can skip for senior-focused topics)
3. **Promise**: What you'll learn by the end
4. **Prerequisites**: What you need to know/have installed

Example:
> Have you ever wondered why some Spring beans aren't getting injected? Today we'll explore component scanning in Spring Boot and how to avoid common pitfalls. By the end, you'll understand exactly when Spring finds your beans and when it doesn't.
>
> **Prerequisites**: You should be familiar with basic Spring concepts like beans and dependency injection. We'll use Spring Boot 3.2 and Java 17.

### Section Transitions
Help readers follow along:
- "Now that we've set up the repository, let's..."
- "With the service layer in place, we can..."
- "Before we continue, let's understand..."

### Explaining Concepts (Layered Approach)
**Layer 1** (Quick for seniors): The technical fact
**Layer 2** (Detail for juniors): What it means practically

Example:
> The `@Transactional` annotation makes this method run in a database transaction. **This means** if anything goes wrong, all the database changes in this method will be rolled back automatically.

## Grammar & Punctuation

### Non-Native Speaker Tips

#### Common Mistakes to Watch For
1. **Article usage**: 
   - ✅ "The Spring framework provides..."
   - ❌ "Spring framework provides..."
   - **Tip**: When in doubt with class/interface names, no article: "ArrayList is..." not "The ArrayList is..."

2. **Preposition choices**:
   - "depends **on**" (not "depends of")
   - "different **from**" (not "different than")
   - "consists **of**" (not "consists from")
   - "talk **about**" (not "talk of")

3. **Verb forms after "to"**:
   - ✅ "Spring allows you **to inject** dependencies"
   - ❌ "Spring allows you **to injecting** dependencies"

4. **Countable vs uncountable**:
   - "information" (uncountable): "Here's some useful information"
   - "code" (uncountable in general): "Here's the code" not "Here are codes"
   - "advice" (uncountable): "some advice" not "an advice"

5. **Present perfect usage**:
   - Use for recent/relevant past: "We've created the service class"
   - Use for experience: "I've worked with Spring for years"
   - Simple past for specific time: "In 2020, Spring released version 5.3"

#### Simplification Strategies
When tempted to use complex words, try these substitutions:

| Instead of | Use |
|------------|-----|
| utilize | use |
| facilitate | help, make easier |
| implement (when vague) | create, build, write |
| leverage | use |
| demonstrate | show |
| obtain | get |
| modify | change |
| initiate | start |
| terminate | stop, end |
| subsequent | next, following |
| prior to | before |
| in order to | to |
| due to the fact that | because |

#### Sentence Structure
- **Keep it simple**: One main idea per sentence
- **Short is good**: 15-25 words is a good target
- **Break up long sentences**: If using "and" more than once, probably too long
- **Active voice**: "Spring creates the bean" not "The bean is created by Spring"
- **Put the main point first**: "We use @Autowired to inject dependencies" not "To inject dependencies, what we use is @Autowired"

## Grammar & Punctuation

### Numbers
- **Spell out**: zero through nine (unless mixing with 10+: "5 apples and 110 oranges")
- **Spell out**: ordinal numbers first through ninth; use numerals for 10th+
- **Use numerals**: versions (Java 17, Spring Boot 3.2), actual values (5%, 8GB)
- **Use symbol %**: always with numerals, closed up (95% test coverage)
- **Centuries**: usually numerals (21st century)
- **Commas**: use in numbers 1,000+ (1,024 bytes), except Java numeric literals
- **Code numbers**: follow Java conventions (no commas: `int count = 1000000;`)

### Java-Specific Number Usage
- **Version numbers**: Java 17, Spring 6.1.2, Maven 3.9
- **Memory**: 512MB, 2GB (no space), 1,024 bytes (with comma in prose)
- **Ports**: 8080, 3306 (no commas)
- **Collection sizes**: "an array with 100 elements" (spell out or numeral is fine)

### Dates & Time
- **Decades**: 1980s or '80s
- **Time**: A.M./P.M. or a.m./p.m. (be consistent)

### Abbreviations & Acronyms
- **Expand on first use** unless well-known to audience (AI, API, CLI, CPU, HTML, IP, UI, UX)
- **Capitalize when expanded** only if proper noun (KPI but AWS)
- **In headings**: expand acronyms unless very common
- **Units of measure**: no hyphen (32 MB hard drive, not 32-MB); hyphenate when spelled out (32-megabyte hard drive)
- **K vs k**: K = 1,024; k = 1,000 (64 K memory = 65,536; 56 kbps = 56,000 bps)
- **US/UK**: spell out on first mention, then use acronym without periods

### Punctuation Rules
- **Serial comma**: always use (this, that, and the other)
- **Quotation marks**: commas and periods go inside
- **Curly quotes**: use in regular text (" "), not code
- **Straight quotes**: use in code and constant-width text
- **Em dashes**: closed (no spaces around them)
- **Ellipses**: closed (no spaces around them)
- **Colon**: lowercase first letter after colon (except in headings)
- **Footnotes**: markers appear *after* punctuation in running text
- **Parentheses**: always roman, even with italic contents; use square brackets for nested parentheticals

## Headings

### Capitalization
- **A-level & B-level**: Title case (capitalize first letter of each word, except articles, conjunctions, and always-lowercase technical terms)
- **C-level**: Sentence case (initial cap on first word only, except proper nouns and word after colon)
- **D-level** (rare): Sentence case, run-in with paragraph, period at end
- **Sidebar titles**: Title case
- **Admonition titles**: Title case (optional)

### Heading Rules
- **No inline formatting**: no bold, italic, or code font in headings
- **Expand acronyms** unless very common to audience
- **Never follow heading with**: another heading or admonition without body text
- **Hyphenated words**: capitalize both parts if second word is main word (Big-Endian, Built-in)
- **Prepositions**: four letters or fewer not capitalized, unless part of verb phrase (Set Up Your Operating System)
- **Subordinating conjunctions**: always capitalize (as, if, that, because), even if ≤4 letters

## Lists

### General List Rules
- **Sentence-cased**: capitalize first word of each item
- **No connecting punctuation**: treat as separate items (no commas, semicolons, or "and" between items)
- **Periods**: only if one item forms complete sentence (then all items get periods, even fragments)

### List Types
1. **Bulleted**: unordered items, series
   - Nested bullets use em dashes
   - Convert to variable lists if entries are term + definition

2. **Numbered**: ordered steps, chronological items

3. **Variable**: terms with definitions/explanations
   - Format: *Term* followed by definition

## Typography & Font Conventions

| Element | Style | Example |
|---------|-------|---------|
| Filenames, extensions, paths | *Italic* | *hello.cs*, *.jpeg*, */usr/local* |
| URLs, email, domains | *Italic* | *https://example.com* |
| Emphasized words | *Italic* | *Don't do this!* |
| First instance of technical term | *Italic* | *recursion* |
| Code blocks | `Constant width` | `def hello():` |
| Language elements (classes, methods, variables, commands) | `Constant width` | `System.Web.UI`, `while` loop, `grep` |
| SQL commands | `CONSTANT WIDTH CAPS` | `SELECT`, `INSERT` |
| Placeholders in code syntax | *`Constant width italic`* | `login:` *`username`* |
| User input/commands | **`Constant width bold`** | **`npm install`** |
| Packages/libraries | Roman, cased per convention | NumPy, scikit-learn, TensorFlow |
| Menu items, keyboard keys | Roman body text | File menu, Ctrl key, Alt-N |

### Code-Specific Conventions
- **Straight quotes** in code (not curly)
- **Preserve backticks** in Unix commands
- **Replace tabs** with appropriate spaces before conversion
- **Line length**: varies by series (see style guide table)
- **Syntax highlighting**: apply using appropriate lexer

## Cross-References

### Format Examples
- **Chapters**: See Chapter 27
- **Sections**: See "Treatment" on page xx
- **Figures**: as shown in Figure 1-1
- **Sidebars**: See "A Note for Mac Users" on page xx

### Numbering
- Use hyphens, not en dashes (Figure 1-2, not Figure 1–2)
- First number = chapter number
- Include specific in-text reference before every formal figure/table/example

## Figures, Tables & Examples

### Titles/Captions
- **Sentence case**: except proper nouns
- **No period** at end of captions/titles
- **Code styling allowed** within titles
- **Figure word groupings**: initial cap first word only, no periods

### Requirements
- **Every formal element** needs specific in-text reference before it appears
- **Don't introduce with**: colons or phrases like "in the following figure"
- **Unnumbered elements**: only for content not discussed at length or referenced again

## Generative AI Content

### Chatbot/UI Interactions
Display in blockquotes with italics to separate prompts from responses:

> *Prompt*: Can you write some text?
>
> *ChatGPT*: Sure can!

- Keep AI output verbatim
- Human prompts can be lightly edited
- Acknowledge AI contribution if edited

### Code/Programming Context
Display in code blocks with paragraphs separating prompt and response:

```
prompt = "Write an email..."
output = generator(prompt)
print(output[0]['generated_text'])
```

No syntax highlighting; keep content mostly verbatim.

## Links & URLs

### Best Practices
- **Anchor to descriptive text**: "Navigate to the [O'Reilly home page](https://oreilly.com)"
- **Avoid generic anchors**: not "click here" or "this website"
- **Don't link to**: Amazon, Apple, or Google product pages (can mention "available on Amazon" without link)
- **Shortened URLs**: use oreil.ly internally
- **Footnotes**: must contain more than just URL; include context or full citation

## Bibliographical Citations

### System
Use Chicago's "Notes and Bibliography" system (or Author-Date if preferred; be consistent)

### In-Text References
- **Up to 2 authors**: include all names
- **3+ authors**: first name + "et al."
- **First reference**: include author and publisher
- **Subsequent references**: title only
- **O'Reilly books**: note "O'Reilly" in parentheses; link to catalog page anchored to title

## Word List Highlights

### Common Technical Terms
- **One word**: backend, codebase, dataset, datatype, filename, filesystem, frontend, namespace, offline, online, username, website
- **Hyphenated**: command-line (adj), drag-and-drop (n), end-user (adj), real-time (adj), server-side (adj), client-side (adj)
- **Two words**: data center (or datacenter, be consistent), call stack, home page, road map (or roadmap)
- **Capitalization**: Boolean (concept), Internet, JavaScript, DevOps, Unix
- **Avoid possessive** with singular nouns ending in "s" (Windows Start menu, not Windows's)

### Prefixes (Close Up)
micro-, meta-, multi-, pseudo-, re- (except re-create, re-identification), non-, sub-, co-

### Common Mistakes & Quick Fixes

#### Tense Consistency in Tutorials
**Choose one tense and stick with it**:

**Present tense** (recommended for tutorials):
- ✅ "We create a new class and add the annotation"
- ✅ "This method returns an Optional"

**Future tense** (also acceptable):
- ✅ "We'll create a new class and add the annotation"
- ✅ "This method will return an Optional"

**Avoid mixing**:
- ❌ "We'll create a class and add the annotation. This method returns an Optional."

#### Pronoun Usage
**Be consistent with your pronouns**:

**First person plural "we"** (recommended for tutorials):
- ✅ "We'll start by creating the repository"
- Creates collaborative feeling

**Second person "you"** (for instructions):
- ✅ "You need to add this dependency"
- More direct

**Can mix these two**:
- ✅ "You'll need Java 17 installed. Let's start by creating a new project."

**Avoid**:
- ❌ Third person ("The developer should...") - too formal
- ❌ First person singular "I" - save for personal opinions/experiences

#### Code Explanation Patterns

**Pattern 1: Before → Code → After**
> We need a configuration class for our database settings.
>
> ```java
> @Configuration
> public class DatabaseConfig { ... }
> ```
>
> This tells Spring to look here for bean definitions.

**Pattern 2: Code → Inline comments**
```java
@Service
public class UserService {
    @Autowired  // Spring will inject this dependency
    private UserRepository repository;
}
```

**Pattern 3: Code → Line-by-line breakdown**
> ```java
> public Optional<User> findUser(Long id) {
>     return repository.findById(id);
> }
> ```
>
> Let's break this down:
> - `Optional<User>`: We return an Optional to handle the "not found" case safely
> - `repository.findById(id)`: JPA's built-in method to query by primary key
> - The Optional will be empty if no user exists with that ID

**Choose based on complexity**:
- Simple code: Pattern 1
- Medium complexity: Pattern 2  
- Complex/teaching: Pattern 3

## Miscellaneous Rules

- **Companies are singular**: "Apple emphasizes...it dominates" (not "they dominate")
- **No hyphen**: between adverb and modified word (incredibly wide, not incredibly-wide)
- **Obscenities**: avoid or obscure (grawlix, em dash)
- **Voice**: maintain author's voice; avoid wholesale changes to person/perspective
- **Tone**: conversational, user-friendly; assume intelligent reader learning something new
- **Between/among**: between (2 items), among (3+)
- **Each other/one another**: each other (2), one another (3+)
- **American spellings**: always
- **Common foreign terms**: roman (en masse)

## Usage Notes

### When Applying This Skill
1. Check term in O'Reilly Word List first
2. Consult Chicago Manual of Style for items not covered
3. Use Merriam-Webster as final reference
4. Document project-specific exceptions in book's word list
5. Maintain consistency within project
6. Consider electronic format implications
7. Prioritize clarity and accessibility

### Special Considerations
- Avoid stacking admonitions, sidebars, or headings
- Introduce unnumbered code blocks with colons
- Use conversational tone with active verbs
- Match on-screen capitalization for software elements
- Quote multiword element names if lowercase/mixed case on screen