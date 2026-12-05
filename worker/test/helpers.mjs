export function fakeGithub() {
  const issues = []; const comments = []; let next = 1;
  return {
    issues, comments,
    async findOpenIssueByTitle(title) { return issues.find(i => i.state === 'open' && i.title === title) || null; },
    async openIssue(title, body, labels) { const n = next++; issues.push({ number: n, title, body, labels, state: 'open' }); return { number: n, url: 'https://github.com/x/y/issues/' + n }; },
    async addComment(number, body) { comments.push({ number, body }); },
  };
}
