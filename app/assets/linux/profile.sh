# Sith Linux, for every login shell
export PATH="$HOME/.local/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin" BROWSER=xdg-open EDITOR=nano
[ -t 1 ] && [ ! -e /var/lib/sith/ready ] && sith-setup
[ /usr/local/share/sith/skills -nt "$HOME/.config/sith/skills" ] && sith-skills -q
true
